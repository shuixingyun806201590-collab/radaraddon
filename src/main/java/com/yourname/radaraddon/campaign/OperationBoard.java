package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.saveddata.SavedData;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import static com.yourname.radaraddon.campaign.OperationRequest.*;

/** A draft belongs to the save. Only the server thread can claim it or append marks. */
final class OperationBoard extends SavedData {
    final OperationAtlas map=new OperationAtlas();
    private final Map<UUID,Long> reads=new HashMap<>(), edits=new HashMap<>();
    private CompoundTag plan=new CompoundTag();
    private long revision=UUID.randomUUID().getLeastSignificantBits(), missingSince=-1;
    static OperationBoard load(CompoundTag t){
        OperationBoard b=new OperationBoard();
        b.plan=t.getCompound("draft");return b;
    }
    @Override public CompoundTag save(CompoundTag t){t.put("draft",plan.copy());return t;}
    static void handle(ServerPlayer player,OperationRequest q){
        ServerLevel l=player.serverLevel().getServer().overworld();
        OperationBoard b=l.getDataStorage().computeIfAbsent(OperationBoard::load,OperationBoard::new,"radaraddon_operations");
        long now=l.getGameTime();
        boolean edit=q.action()!=READ;
        var limit=edit?b.edits:b.reads;
        UUID user=player.getUUID();
        if(now<limit.getOrDefault(user,-1L)) return;
        limit.put(user,now+(edit?1:8));
        if(edit && !CompanyHallActionPacket.requireNearHall(player,q.hall())) {
            b.reply(player,q,"请回到呼叫电台附近");return;
        }
        b.map.refresh(l,q.action()==CREATE && !b.plan.hasUUID("owner"));
        if(b.plan.hasUUID("owner")) {
            CompoundTag city=b.map.city(b.plan.getInt("target"));
            if(b.map.atlas.getBoolean("enabled")&&(city==null||city.getLong("site")!=b.plan.getLong("site")||city.getBoolean("held"))) b.clear();
            else {
                boolean online=l.getServer().getPlayerList().getPlayer(b.plan.getUUID("owner"))!=null;
                if(online) b.missingSince=-1;
                else if(b.missingSince<0) b.missingSince=now;
            }
        }
        String msg=edit?b.edit(user,player.getGameProfile().getName(),q,now):"";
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
            if(c==null||q.atlas()!=map.version)return "地图已更新，请重新确认";
            if(c.getBoolean("held")||c.getBoolean("locked")||!c.contains("tile"))return "该城市暂不可选";
            plan.putInt("target",q.id());plan.putLong("site",c.getLong("site"));
            plan.putUUID("key",UUID.randomUUID());plan.put("marks",new ListTag());owner(user,name);return "已建立全服计划";
        }
        if(!plan.hasUUID("owner")||q.plan()!=plan.getUUID("key").getLeastSignificantBits())return "计划已变更";
        boolean mine=plan.getUUID("owner").equals(user);
        if(q.action()==CANCEL) {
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
        if(q.action()!=READ||q.plan()!=revision) {t.put("plan",plan.copy());t.putLong("rev",revision);}
        t.putBoolean("available",available(p.serverLevel().getServer().overworld().getGameTime()));
        if(!msg.isEmpty())t.putString("msg",msg);
        CampaignNetwork.operations(p,new OperationSnapshot(t));
    }
}
