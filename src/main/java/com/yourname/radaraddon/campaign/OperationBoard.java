package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.logistics.SeaLanding;
import static com.yourname.radaraddon.campaign.OperationRequest.*;

/** A draft belongs to the save. Only the server thread can claim it or append marks. */
final class OperationBoard extends SavedData {
    final OperationAtlas map=new OperationAtlas();
    private final Map<UUID,Long> reads=new HashMap<>(), edits=new HashMap<>();
    private CompoundTag plan=new CompoundTag();
    // Kept out of the radio snapshot. A forced siege may run without a draft.
    private CompoundTag settlements=new CompoundTag();
    private long revision=UUID.randomUUID().getLeastSignificantBits(), missingSince=-1;
    static OperationBoard load(CompoundTag t){
        OperationBoard b=new OperationBoard();
        b.plan=t.getCompound("draft");
        b.settlements=t.getCompound("settlements92").copy();
        return b;
    }
    @Override public CompoundTag save(CompoundTag t){
        t.put("draft",plan.copy());
        if(!settlements.isEmpty())t.put("settlements92",settlements.copy());
        return t;
    }
    void beginRewards(int slot){
        var row=new CompoundTag();
        row.putUUID("battle",active()==slot && plan.hasUUID("key")?plan.getUUID("key"):UUID.randomUUID());
        settlements.put(Integer.toString(slot),row);
        setDirty();
    }
    void endRewards(int slot){
        String key=Integer.toString(slot);
        if(settlements.contains(key)){settlements.remove(key);setDirty();}
    }
    private CompoundTag ledger(int slot){
        String key=Integer.toString(slot);
        // Old saves have a siege but no separate settlement ledger.
        if(!settlements.getCompound(key).hasUUID("battle"))beginRewards(slot);
        return settlements.getCompound(key);
    }
    UUID battleId(int slot){return ledger(slot).getUUID("battle");}
    Map<UUID,Integer> distribute(int slot,String event,long second,Map<UUID,Integer> weights,int pool){
        var paid=SiegePayouts.allocate(ledger(slot),event,second,weights,pool);
        if(!paid.isEmpty())setDirty();
        return paid;
    }
    static OperationBoard get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(OperationBoard::load,OperationBoard::new,"radaraddon_operations");
    }
    int active(){return plan.getBoolean("active")?plan.getInt("target"):-1;}
    CityDefense defense(int slot){
        return slot>=0 && active()==slot ? CityDefense.forSite(slot,plan.getLong("site"),!plan.getBoolean("bionicRoster")) : null;
    }
    boolean matches(CampaignCityData cd,int slot){
        return cd.vertex(slot)&&OperationAtlas.site(cd,slot)==plan.getLong("site");
    }
    String status(){
        return plan.getString("phase")+"，已占 "+plan.getInt("held")+"/"+plan.getInt("total")+"，剩余 "+plan.getInt("left")+" 秒";
    }
    boolean landing(int slot){return slot>=0 && active()==slot && plan.getBoolean("landing");}
    // Also use the sampled shore of a coastal city reached by land. Older plans only copied it for landing battles.
    CompoundTag shore(CampaignCityData cd,int slot){
        if(slot<0 || active()!=slot || !matches(cd,slot) || sponsor()==null)return null;
        if(plan.contains("shoreX") && plan.contains("shoreZ"))return plan;
        var chart=cd.charts[slot];
        if(chart==null || !chart.contains("shoreX") || !chart.contains("shoreZ"))return null;
        return landing(slot) || chart.getBoolean("coast") || chart.getBoolean("port") ? chart : null;
    }
    boolean carrier(ServerLevel level,CampaignCityData cd,int slot,boolean dispatch){
        var shore=shore(cd,slot);
        if(shore==null)return false;
        int x=cd.x[slot],z=cd.z[slot],r=cd.radius[slot],sx=shore.getInt("shoreX"),sz=shore.getInt("shoreZ");
        return dispatch ? SeaLanding.tick(level,sponsor(),x,z,r,sx,sz)
                : SeaLanding.participating(level,sponsor(),x,z,r,sx,sz);
    }
    static final String CARRIER_NOTICE="航母正在按波次投放驻军，本场暂不派出免费登陆兵";
    String destination(){
        return plan.contains("shoreX")?"建议上岸 X "+plan.getInt("shoreX")+" Z "+plan.getInt("shoreZ"):"就近上岸";
    }
    int remaining(UUID id){return LandingRules.remaining(plan.getCompound("parties").getInt(id.toString()));}
    void deployed(UUID id,int made){
        if(made<=0)return;
        CompoundTag counts=plan.getCompound("parties");
        counts.putInt(id.toString(),LandingRules.PARTY-remaining(id)+made);
        plan.put("parties",counts); changed();
    }
    boolean guardReady(int slot,long now){return guardWait(slot,now)==0;}
    long guardWait(int slot,long now){
        long[] g=plan.getLongArray("guardSlots");
        return g.length!=4?0:g[slot]!=0?Long.MAX_VALUE:Math.max(0,g[slot+2]-now);
    }
    void countGuards(CampaignSavedData d){
        long n=0,z=0;
        for(CampaignUnit u:d.units.values()){
            if(!u.alive() || !CampaignSiegeTanks.siege(u)
                || com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group)!=active())continue;
            if(CityDefense.N90.equals(u.blueprint)||CityDefense.N1000.equals(u.blueprint)||CityDefense.S50.equals(u.blueprint))n=u.contact;
            if(CityDefense.Z90.equals(u.blueprint))z=u.contact;
        }
        long[] old=plan.getLongArray("guardSlots"),next=CityDefense.trackPair(old,d.clock,n,z);
        if(!Arrays.equals(old,next)){plan.putLongArray("guardSlots",next);setDirty();}
    }
    long motorWait(long now,int slot){
        var pair=defense(active());
        boolean shared=pair!=null && pair.sharedMotor();
        if(shared && plan.getBoolean("lastN54")!=(slot==1))return Long.MAX_VALUE;
        long[] m=plan.getLongArray("motorSlots");
        if(m.length!=4)return 0;
        if(shared)slot=0;
        return m[slot]!=0?Long.MAX_VALUE:Math.max(0,m[slot+2]-now);
    }
    void countMotor(CampaignSavedData d){
        long tank=0,ifv=0;
        for(CampaignUnit u:d.units.values()){
            if(!u.alive()||!CampaignSiegeTanks.siege(u)
                    ||com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group)!=active())continue;
            if(CityDefense.N54.equals(u.blueprint))tank=u.contact;
            if(CityDefense.IFV.equals(u.blueprint))ifv=u.contact;
        }
        var pair=defense(active());
        boolean shared=pair!=null && pair.sharedMotor();
        long[] old=plan.getLongArray("motorSlots");
        long[] next=CityDefense.trackPair(old,d.clock,shared && tank==0?ifv:tank,shared?0:ifv);
        if(!Arrays.equals(old,next)){
            if(shared && next[0]!=0)plan.putBoolean("lastN54",tank!=0);
            plan.putLongArray("motorSlots",next);
            plan.remove("ifvSlots");plan.remove("ifvIssued");setDirty();
        }
    }
    void reinforcement(int town,String status){
        if(town!=active() || status.equals(plan.getString("lift92")))return;
        plan.putString("lift92",status);changed();
    }
    String mode(){return plan.contains("battle92")?plan.getString("battle92"):plan.getBoolean("landing")?"登陆战":"地面战";}
    UUID sponsor(){return plan.hasUUID("owner")?plan.getUUID("owner"):null;}
    void credits(Map<UUID,Integer> town,List<Map<UUID,Integer>> recent,boolean save){
        if(active()>=0)credits(active(),town,recent,save);
    }
    void credits(int slot,Map<UUID,Integer> town,List<Map<UUID,Integer>> recent,boolean save){
        var book=slot==active()?plan:ledger(slot);
        if(save){
            var list=new ListTag();
            for(int i=-1;i<recent.size();i++){
                var row=new CompoundTag();
                (i<0?town:recent.get(i)).forEach((id,n)->row.putInt(id.toString(),n));list.add(row);
            }
            book.put("credits92",list);setDirty();
        }else{
            var list=book.getList("credits92",10);
            if(list.size()!=recent.size()+1)return;
            for(int i=0;i<list.size();i++){
                var row=list.getCompound(i);
                for(String key:row.getAllKeys())try{
                    (i==0?town:recent.get(i-1)).put(UUID.fromString(key),row.getInt(key));
                }catch(IllegalArgumentException ignored){}
            }
        }
    }
    private String beach(ServerLevel l,UUID id,OperationRequest q){
        if(!landing(q.id()) || !plan.hasUUID("key") || q.plan()!=plan.getUUID("key").getLeastSignificantBits())return "登陆任务已变更";
        var d=CampaignSavedData.get(l);
        var cd=CampaignCityData.get(l);
        if(!d.enabled || !d.initialized || d.paused || !CampaignCitySiege.enabled(d) || !matches(cd,q.id())
                || !CampaignCityBuild.operational(cd,q.id()) || CampaignSiegeData.get(l).taken.contains(q.id()))return "本场暂不可增援";
        if(carrier(l,cd,q.id(),false))return CARRIER_NOTICE;
        var shore=shore(cd,q.id());
        if(shore==null)return "未找到可用滩头，请现场登陆";
        if(remaining(id)<=0)return "本场登陆名额已用完";
        var from=new net.minecraft.world.phys.Vec3(shore.getInt("shoreX")+.5,64,shore.getInt("shoreZ")+.5);
        from=new net.minecraft.world.phys.Vec3(from.x,RemoteVehicle.surface(l,from),from.z);
        var to=new net.minecraft.world.phys.Vec3(cd.x[q.id()],from.y,cd.z[q.id()]);
        int n=RegionOrders.deploy(l,q.id(),id,from,to,Math.min(5,remaining(id)));
        if(n<=0)return "步兵编制已满或滩头不可用，未扣名额";
        deployed(id,n);
        return "§a滩头已派出 "+n+" 人，剩余 "+remaining(id);
    }
    static void resetVehicleSlots(CompoundTag plan){
        plan.remove("guardSlots");
        plan.remove("motorSlots");
        plan.remove("lastN54");
    }
    void start(ServerLevel l){
        resetVehicleSlots(plan);
        CompoundTag city=map.city(plan.getInt("target"));
        boolean land=CampaignSiegeData.get(l).territory.path(CampaignCityData.get(l),plan.getInt("target"));
        plan.putString("battle92",land?"地面战":city!=null&&city.getBoolean("coast")?"登陆战":"空降作战");
        if("登陆战".equals(mode()))plan.putBoolean("landing",true);
        if(city!=null && (city.getBoolean("coast") || city.getBoolean("port"))
                && city.contains("shoreX") && city.contains("shoreZ")){
            plan.putInt("shoreX",city.getInt("shoreX"));plan.putInt("shoreZ",city.getInt("shoreZ"));
        }
        plan.putBoolean("active",true);
        plan.putInt("left",7200);
        plan.remove("phase");
        changed();
    }
    boolean phase(String s,int held,int total){
        if(s.equals(plan.getString("phase"))&&held==plan.getInt("held")&&total==plan.getInt("total"))return false;
        plan.putString("phase",s);plan.putInt("held",held);plan.putInt("total",total);changed();return true;
    }
    boolean expired(){
        if(active()<0)return false;
        int left=plan.getInt("left")-1;
        plan.putInt("left",left);setDirty();return left<=0;
    }
    void firstTake(int slot,int id){
        if(active()!=slot)return;
        BitSet seen=BitSet.valueOf(plan.getLongArray("seen"));
        if(seen.get(id))return;
        seen.set(id);plan.putLongArray("seen",seen.toLongArray());plan.putInt("left",7200);changed();
    }
    void end(int slot){endRewards(slot);if(active()==slot)clear();}
    private String execute(ServerLevel l,UUID user,OperationRequest q){
        if(!plan.hasUUID("owner")||q.plan()!=plan.getUUID("key").getLeastSignificantBits()
                ||q.id()!=plan.getInt("target"))return "计划已变更";
        if(!user.equals(plan.getUUID("owner")))return "仅发起人可施行计划";
        if(active()>=0)return "计划已施行";
        CampaignSavedData d=CampaignSavedData.get(l);
        if(!d.enabled||!d.initialized||d.paused)return "战役未启用或已暂停";
        var city=map.city(q.id());
        if(city==null||city.getBoolean("locked")||city.getBoolean("held")||!matches(CampaignCityData.get(l),q.id()))return "目标不可进攻";
        return CampaignCitySiege.launch(l,d,this,q.id());
    }
    static void handle(ServerPlayer player,OperationRequest q){
        ServerLevel l=player.serverLevel().getServer().overworld();
        OperationBoard b=get(l);
        long now=l.getGameTime();
        boolean edit=q.action()!=READ;
        var limit=edit?b.edits:b.reads;
        UUID user=player.getUUID();
        if(now<limit.getOrDefault(user,-1L)) return;
        limit.put(user,now+(edit?1:8));
        if(!com.yourname.radaraddon.industry.Industry.ENABLED && (q.action()==13 || (!edit && q.id()==-9))) return;
        if(q.action()==13) {
            com.yourname.radaraddon.industry.ParkOps.handle(player,q.points(),false);
            return;
        }
        if(!edit && q.id()==-9) {
            CompoundTag survey=new CompoundTag();
            survey.putIntArray("minerals",com.yourname.radaraddon.industry.IndustrialData.get(l)
                    .visible(user,player.getBlockX(),player.getBlockZ()));
            CampaignNetwork.operations(player,new OperationSnapshot(survey));
            return;
        }
        if(edit && !CompanyHallActionPacket.requireNearHall(player,q.hall())) {
            b.reply(player,q,"请回到呼叫电台附近");return;
        }
        b.map.refresh(l,q.action()==EXECUTE||q.action()==CREATE && !b.plan.hasUUID("owner"));
        if(b.plan.hasUUID("owner")) {
            CompoundTag city=b.map.city(b.plan.getInt("target"));
            if(b.active()<0&&b.map.atlas.getBoolean("enabled")&&(city==null||city.getLong("site")!=b.plan.getLong("site")||city.getBoolean("held"))) b.clear();
            else {
                boolean online=l.getServer().getPlayerList().getPlayer(b.plan.getUUID("owner"))!=null;
                if(online) b.missingSince=-1;
                else if(b.missingSince<0) b.missingSince=now;
            }
        }
        String msg=q.action()==BEACH?b.beach(l,user,q):q.action()==EXECUTE?b.execute(l,user,q):edit?b.edit(user,player.getGameProfile().getName(),q,now):"";
        b.reply(player,q,msg);
    }
    private void clear(){plan=new CompoundTag();missingSince=-1;changed();}
    private void changed(){revision++;setDirty();}
    private void owner(UUID user,String name){
        plan.putUUID("owner",user);plan.putString("author",name);
        missingSince=-1;changed();
    }
    private boolean available(long now){return missingSince>=0 && now-missingSince>=6000;}
    String edit(UUID user,String name,OperationRequest q,long now) {
        if(!map.atlas.getBoolean("enabled"))return "战区未启用";
        if(q.action()==CREATE) {
            if(plan.hasUUID("owner"))return "已有全服计划，请加入标绘";
            CompoundTag c=map.city(q.id());
            if(c==null||(q.atlas()!=map.version && q.plan()!=c.getLong("site")))return "地图已更新，请重新确认";
            if(c.getBoolean("held")||c.getBoolean("locked")||!c.contains("tile"))return "该城市暂不可选";
            plan.putInt("target",q.id());plan.putLong("site",c.getLong("site"));
            plan.putBoolean("bionicRoster",true);
            plan.putUUID("key",UUID.randomUUID());plan.put("marks",new ListTag());owner(user,name);return "已建立全服计划";
        }
        if(!plan.hasUUID("owner")||q.plan()!=plan.getUUID("key").getLeastSignificantBits())return "计划已变更";
        boolean mine=plan.getUUID("owner").equals(user);
        if(q.action()==CANCEL) {
            if(active()>=0)return "攻城已开始";
            if(!mine)return "仅发起人可以撤销计划";
            clear();return "已撤销计划";
        }
        if(q.action()==TAKE) {
            if(!available(now))return "发起人离线满五分钟后可以接管";
            owner(user,name);return "已接管计划";
        }
        ListTag marks=plan.getList("marks",10);
        if(q.action()==UNDO||q.action()==ERASE) {
            for(int i=marks.size()-1;i>=0;i--){
                CompoundTag m=marks.getCompound(i);
                boolean own=m.getUUID("by").equals(user);
                if(q.action()==UNDO?own:m.getInt("id")==q.id()&&(mine||own)){
                    marks.remove(i);changed();return "";
                }
            }
            return "没有可移除的标绘";
        }
        if(marks.size()>=128)return "标绘已满，请先清理";
        int[] pts=q.points();
        int kind=q.action();
        if(kind<INK||kind>STAMP||pts.length%2!=0||pts.length>192||
            (kind>=LABEL?pts.length!=2:(kind==INK||kind==ARROW)?pts.length<4:pts.length!=4))return "标绘格式无效";
        for(int n:pts) if(n < -30000000 || n > 30000000)return "超出地图范围";
        String label=kind>=LABEL?q.text().strip():"";
        if(kind>=LABEL&&(label.isEmpty()||label.contains("§")||label.chars().anyMatch(Character::isISOControl)))return "请输入有效文字";
        CompoundTag mark=new CompoundTag();
        int serial=plan.getInt("serial")+1;plan.putInt("serial",serial);
        mark.putInt("id",serial);mark.putInt("kind",kind);mark.putUUID("by",user);
        mark.putIntArray("points",pts);mark.putString("label",label);marks.add(mark);changed();return "";
    }
    private void reply(ServerPlayer p,OperationRequest q,String msg){
        CompoundTag t=new CompoundTag();
        if(q.atlas()!=map.version) {t.put("atlas",map.atlas); t.putLong("version",map.version);}
        var level=p.serverLevel().getServer().overworld();
        boolean reserved=landing(active()) && carrier(level,CampaignCityData.get(level),active(),false);
        // Moving in and out of range refreshes the existing button without spending any of the player's quota.
        long view=reserved ? ~revision : revision;
        if(q.action()!=READ||q.plan()!=view) {
            var snapshot=plan.copy();
            snapshot.putInt("quota",reserved?0:remaining(p.getUUID()));
            snapshot.remove("credits92");snapshot.remove("parties");snapshot.remove("ifvSlots");
            snapshot.remove("guardSlots");snapshot.remove("motorSlots");
            t.put("plan",snapshot);t.putLong("rev",view);
        }
        if(active()>=0)t.putInt("left",plan.getInt("left"));
        t.putBoolean("available",available(p.serverLevel().getServer().overworld().getGameTime()));
        if(!msg.isEmpty())t.putString("msg",msg);
        CampaignNetwork.operations(p,new OperationSnapshot(t));
    }
}
