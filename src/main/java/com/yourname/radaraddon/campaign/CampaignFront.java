package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * 战线（用户 10-20）：节点被毁 → 原址成为据点、控制区收缩；玩家坚守 capture_hold 秒占领（期间轰炸机编队来炸据点，
 * 每颗落在据点上的炸弹扣进度）；占领后敌方必须有本区的工兵补给点才能夺回：没有就先刷一个，再出动工兵直升机，
 * 落地（据点内无玩家）满着陆时间即夺回、节点在原址重建。快速测试：/campaign capture start|fast。
 * 由 CampaignRuntime 每 20 tick 调一次；所有状态在 CampaignSavedData.sites/depotDue。
 */
public final class CampaignFront {
    private CampaignFront(){}
    /** 工兵补给点的节点号：12 + 控制区（每区至多一个）。普通节点仍是 0..11。 */
    public static final int DEPOT_BASE=12;
    /** 工兵直升机距据点多近（水平）算到场。 */
    static final double ENGINEER_ARRIVE=160;
    /** 快速测试的时长（tick）。 */
    static final long FAST_HOLD=120*20,FAST_FIRST_WAVE=10*20,FAST_WAVE=45*20,FAST_ABANDON=300*20,FAST_DEPOT=10*20,FAST_RETAKE=20*20,FAST_LANDING=10*20;
    static final long LANDING=30*20;

    public static int depotId(int zone){return DEPOT_BASE+zone;}
    public static CampaignSite siteOfNode(CampaignSavedData d,int node){for(CampaignSite s:d.sites)if(s.node==node&&s.active())return s;return null;}
    /** 据点争夺/占领期间原节点不在别处重建（它要么被占领、要么由工兵在原址夺回）。 */
    public static boolean holdsNode(CampaignSavedData d,int node){return siteOfNode(d,node)!=null;}

    /** 节点刚被摧毁：原址变成争夺中的据点，控制区收缩。打击节点/工兵补给点不产生据点。 */
    public static void contest(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.strike()||n.depot()||n.nuked||holdsNode(d,n.id)||n.zone<0||n.zone>=d.regions.size()||CampaignNuke.ruined(d,n.pos.x,n.pos.z))return; // a nuked spot cannot be captured
        CampaignSite s=new CampaignSite();s.id=d.nextSite++;s.node=n.id;s.zone=n.zone;s.nodeType=n.type;s.pos=n.pos;s.state=CampaignSite.CONTESTED;
        s.createdAt=d.clock;s.changedAt=d.clock;s.fromRadius=0;s.radius=CampaignSite.CONTESTED_R;s.need=d.config.ticks("capture_hold");s.lastHeld=d.clock;
        s.nextWave=d.clock+d.config.ticks("capture_wave");d.sites.add(s);d.setDirty();updateHoles(d);
        all(l,"§6[战役] "+typeName(n.type)+"节点被摧毁，"+(n.zone+1)+" 区控制范围收缩。在据点 #"+s.id+"（"+(int)s.pos.x+", "+(int)s.pos.z+"）坚守 "+duration(s.need)+" 即可占领；期间敌方会派轰炸机编队空袭据点。");
        RadarAddonMod.LOGGER.info("Campaign site {} contested at node {} ({})",s.id,n.id,s.pos);
    }

    /** /campaign capture start：把离玩家最近的节点当场判毁（不给奖励）并开一个快速测试据点。 */
    public static String startTest(ServerLevel l,CampaignSavedData d,Vec3 at){
        CampaignNode best=null;for(CampaignNode n:d.nodes.values())if(!n.disabled&&!n.strike()&&!n.depot()&&(best==null||n.pos.distanceToSqr(at)<best.pos.distanceToSqr(at)))best=n;
        if(best==null)return "§c没有可用的节点";
        CampaignRuntime.scuttle(l,d,best);best.disabled=true;best.recoverAt=d.clock+d.config.ticks("recovery");best.diagnostic="capture_test";
        contest(l,d,best);CampaignSite s=siteOfNode(d,best.id);if(s==null)return "§c开据点失败";fast(d,s);
        return "§a测试据点 #"+s.id+"（节点 "+best.id+"，"+(int)s.pos.x+", "+(int)s.pos.z+"）：坚守 2 分钟，10 秒后第一波轰炸机";
    }
    /** /campaign capture fast：离玩家最近的据点改成快速测试节奏。 */
    public static String fastNearest(CampaignSavedData d,Vec3 at){
        CampaignSite s=nearest(d,at);if(s==null)return "§c附近没有据点";fast(d,s);
        return "§a据点 #"+s.id+" 已切到快速测试："+(s.state==CampaignSite.CONTESTED?"坚守 2 分钟，波次 45 秒":"补给点 10 秒、夺回 20 秒后出动、着陆 10 秒");
    }
    private static void fast(CampaignSavedData d,CampaignSite s){
        s.fast=true;
        if(s.state==CampaignSite.CONTESTED){s.need=Math.min(s.need,FAST_HOLD);s.hold=Math.min(s.hold,s.need-20);s.nextWave=Math.min(s.nextWave,d.clock+FAST_FIRST_WAVE);}
        if(s.state==CampaignSite.CAPTURED){s.nextRetake=Math.min(s.nextRetake,d.clock+FAST_RETAKE);if(d.depotDue[s.zone]>d.clock+FAST_DEPOT)d.depotDue[s.zone]=d.clock+FAST_DEPOT;}
        d.setDirty();
    }
    static CampaignSite nearest(CampaignSavedData d,Vec3 at){CampaignSite best=null;for(CampaignSite s:d.sites)if(s.active()&&(best==null||flat(s.pos,at)<flat(best.pos,at)))best=s;return best;}

    public static void tick(ServerLevel l,CampaignSavedData d){
        for(CampaignSite s:new ArrayList<>(d.sites)){
            if(s.state==CampaignSite.CONTESTED)contested(l,d,s);
            else if(s.state==CampaignSite.CAPTURED)captured(l,d,s);
            else if(d.clock-s.changedAt>CampaignSite.ANIM_TICKS){d.sites.remove(s);d.setDirty();}
        }
        updateHoles(d);
    }

    /** 控制区上的洞（服务器即时；CampaignRegion.contains 会避开它们：敌方不在占领区选址、不当作本区）。 */
    public static void updateHoles(CampaignSavedData d){
        for(CampaignRegion r:d.regions)r.holes.clear();
        for(CampaignSite s:d.sites)if(s.active()&&s.zone>=0&&s.zone<d.regions.size())d.regions.get(s.zone).holes.add(new Vec3(s.pos.x,s.radius,s.pos.z));
    }

    // ---------------- 争夺：坚守、轰炸机波次 ----------------
    private static void contested(ServerLevel l,CampaignSavedData d,CampaignSite s){
        List<ServerPlayer> holders=holders(l,d,s);
        if(!holders.isEmpty()){s.hold+=20;s.lastHeld=d.clock;s.holder=holders.get(0).getUUID();}
        else if(d.clock-s.lastHeld>(s.fast?FAST_ABANDON:d.config.ticks("capture_abandon"))){
            close(d,s);recall(d,s.waveGroup);all(l,"§7[战役] 据点 #"+s.id+" 无人坚守，敌方控制区恢复。");return;}
        boolean waveUp=s.waveGroup!=0&&d.units.values().stream().anyMatch(u->u.group==s.waveGroup&&u.alive()&&u.task.equals("RAID"));
        if(!waveUp)s.waveGroup=0;
        if(!waveUp&&d.clock>=s.nextWave){
            // A wave only goes for a held site; an empty one waits (the abandon timer above handles a site nobody holds).
            if(!holders.isEmpty()&&launchWave(l,d,s,"坚守中的据点"))s.nextWave=d.clock+(s.fast?FAST_WAVE:d.config.ticks("capture_wave"));
            else s.nextWave=d.clock+20*30;
        }
        if(s.hold>=s.need){
            s.state=CampaignSite.CAPTURED;s.animateTo(CampaignSite.CAPTURED_R,d.clock);recall(d,s.waveGroup);s.waveGroup=0;s.landing=0;s.engineer=null;
            s.nextRetake=d.clock+(s.fast?FAST_RETAKE:d.config.ticks("retake_gap"));
            CampaignNode depot=d.nodes.get(depotId(s.zone));if((depot==null||depot.disabled)&&d.depotDue[s.zone]<=0)d.depotDue[s.zone]=d.clock+(s.fast?FAST_DEPOT:d.config.ticks("depot_delay"));
            all(l,"§a[战役] 据点 #"+s.id+" 已被占领！"+(s.zone+1)+" 区控制范围进一步收缩。敌方需要工兵补给点支援才能夺回。");
            RadarAddonMod.LOGGER.info("Campaign site {} captured",s.id);
        }
        d.setDirty();
    }
    /** 据点内（水平 capture_radius）的玩家；创造模式只在快速测试或 engage_creative=1 时计入。 */
    static List<ServerPlayer> holders(ServerLevel l,CampaignSavedData d,CampaignSite s){
        double r=d.config.get("capture_radius");List<ServerPlayer> out=new ArrayList<>();
        for(ServerPlayer p:l.players()){if(p.isSpectator()||p.isCreative()&&!s.fast&&d.config.get("engage_creative")<=0)continue;if(flat(CampaignIntel.playerPos(p),s.pos)<=r)out.add(p);}
        return out;
    }
    /** 炸弹落地（CampaignRaids.overTarget）：落在争夺中据点上的，按 capture_penalty 扣坚守进度。 */
    public static void bombed(ServerLevel l,CampaignSavedData d,CampaignUnit u,Vec3 at){
        for(CampaignSite s:d.sites){
            if(s.state!=CampaignSite.CONTESTED||s.waveGroup==0||u.group!=s.waveGroup||flat(at,s.pos)>CampaignRaids.BOMB_RADIUS)continue;
            long loss=Math.round(s.need*d.config.get("capture_penalty"));s.hold=Math.max(0,s.hold-loss);d.setDirty();
            for(ServerPlayer p:holders(l,d,s))p.displayClientMessage(Component.literal("§c据点遭轰炸！坚守进度 -"+duration(loss)),true);
        }
    }
    /** 轰炸机编队（可带护航）空袭据点；同场名额满了返回 false（稍后再试）。 */
    static boolean launchWave(ServerLevel l,CampaignSavedData d,CampaignSite s,String what){
        Vec3 at=s.pos;CampaignNode from=d.nodes.values().stream().filter(n->!n.disabled&&!n.strike()).min(Comparator.comparingDouble(n->flat(n.pos,at))).orElse(null);
        if(from==null)return false;
        int bombers=Math.min((int)d.config.get("capture_bombers"),CampaignRuntime.room(d,CampaignKind.BOMBER)),escorts=Math.min(CampaignRaids.ESCORTS,CampaignRuntime.room(d,CampaignKind.FIGHTER));
        if(bombers<=0)return false;
        int group=(int)d.nextId;Vec3 dir=new Vec3(at.x-from.pos.x,0,at.z-from.pos.z);dir=dir.lengthSqr()<1?new Vec3(0,0,1):dir.normalize();
        for(int i=0;i<bombers+escorts;i++){boolean bomber=i<bombers;CampaignKind k=bomber?CampaignKind.BOMBER:CampaignKind.FIGHTER;
            CampaignUnit u=CampaignRuntime.newUnit(d,from,k,from.pos.add((i-2)*50,(bomber?200:240)+i*6,0));
            if(bomber){u.blueprint=CampaignRuntime.BOMBER_RAID;u.ammo=CampaignRaids.BOMBS;}
            u.group=group;u.battleNode=from.id;u.reinforcement=true;u.task="RAID";u.hostile=s.holder;u.lastKnown=at;u.lastSeen=d.clock;u.vel=dir.scale(k.speed);}
        s.waveGroup=group;d.setDirty();
        double eta=flat(from.pos,at)/CampaignKind.BOMBER.speed;
        all(l,"§4[战役] 敌方轰炸机编队起飞（"+bombers+" 架轰炸机"+(escorts>0?" + "+escorts+" 架护航":"")+"），目标"+what+" #"+s.id+"，约 "+Math.max(1,Math.round(eta/60))+" 分钟后抵达。拦截它们！");
        return true;
    }
    private static void recall(CampaignSavedData d,int group){if(group==0)return;for(CampaignUnit u:d.units.values())if(u.group==group&&u.task.equals("RAID"))u.task="RETURN";}
    /** 核弹命中的据点：直接关闭（控制区洞收回、在空的轰炸机返航、工兵撤回），之后该处是核污染区，不会再开据点。 */
    static void destroyByNuke(CampaignSavedData d,CampaignSite s){recall(d,s.waveGroup);s.waveGroup=0;if(s.engineer!=null){CampaignUnit e=d.units.get(s.engineer);if(e!=null&&e.alive())e.task="RETURN";}close(d,s);}
    private static void close(CampaignSavedData d,CampaignSite s){s.state=CampaignSite.CLOSING;s.animateTo(0,d.clock);s.engineer=null;s.landing=0;d.setDirty();}

    // ---------------- 占领后：工兵补给点与夺回 ----------------
    private static void captured(ServerLevel l,CampaignSavedData d,CampaignSite s){
        CampaignNode depot=d.nodes.get(depotId(s.zone));
        boolean ready=depot!=null&&!depot.disabled&&CampaignRuntime.componentAlive(d,depot,CampaignKind.SUPPLY);
        if(!ready){
            // No supply point to support a retake: the enemy builds one first (after depot_delay; a destroyed one waits twice as long).
            if(s.engineer!=null){CampaignUnit e=d.units.get(s.engineer);if(e!=null&&e.alive())e.task="RETURN";s.engineer=null;s.landing=0;}
            if(depot!=null&&!depot.disabled)return; // standing but its supply post is gone: no retakes until it is replaced
            if(d.depotDue[s.zone]<=0){d.depotDue[s.zone]=d.clock+(s.fast?FAST_DEPOT:d.config.ticks("depot_delay")*(depot!=null?2:1));d.setDirty();}
            if(d.clock>=d.depotDue[s.zone]&&spawnDepot(l,d,s))d.depotDue[s.zone]=0;
            return;
        }
        if(s.engineer!=null){
            CampaignUnit e=d.units.get(s.engineer);
            if(e==null||!e.alive()||!e.task.equals("RETAKE")){
                s.engineer=null;s.landing=0;s.nextRetake=d.clock+(s.fast?FAST_RETAKE:d.config.ticks("retake_gap"));d.setDirty();
                all(l,"§a[战役] 敌方夺回据点 #"+s.id+" 的工兵"+(e==null||!e.alive()?"被击毁":"已撤回")+"。");return;}
            if(flat(e.pos,s.pos)>ENGINEER_ARRIVE){s.landing=0;return;}
            List<ServerPlayer> holders=holders(l,d,s);
            if(!holders.isEmpty()){if(s.landing>0)for(ServerPlayer p:holders)p.displayClientMessage(Component.literal("§e敌方工兵无法在有人坚守的据点着陆"),true);s.landing=0;return;}
            s.landing+=20;d.setDirty();
            if(s.landing>=(s.fast?FAST_LANDING:LANDING))retake(l,d,s,e);
            return;
        }
        if(d.clock<s.nextRetake)return;
        CampaignUnit e=CampaignRuntime.newUnit(d,depot,CampaignKind.HELI,depot.pos.add(0,CampaignRuntime.HELI_ALT,0));
        e.blueprint=CampaignRuntime.HELI_FALLBACK;e.group=(int)d.nextId;e.battleNode=depot.id;e.reinforcement=true;e.task="RETAKE";e.lastKnown=s.pos;e.lastSeen=d.clock;
        Vec3 dir=new Vec3(s.pos.x-depot.pos.x,0,s.pos.z-depot.pos.z);e.vel=(dir.lengthSqr()<1?new Vec3(0,0,1):dir.normalize()).scale(e.kind.speed);
        s.engineer=e.id;s.landing=0;d.setDirty();
        launchWave(l,d,s,"已占领的据点"); // cover for the engineers; a full cap just sends them alone
        all(l,"§4[战役] 敌方从 "+(s.zone+1)+" 区工兵补给点出动工兵直升机，试图夺回据点 #"+s.id+"。在据点坚守或击落它！");
    }
    /** 本区刷一个工兵补给点（节点号 12+区）：没有就新建，被毁过的原节点换址重建。 */
    static boolean spawnDepot(ServerLevel l,CampaignSavedData d,CampaignSite s){
        int id=depotId(s.zone);CampaignNode n=d.nodes.get(id);
        Vec3 site=CampaignRuntime.pickSite(l,d,s.zone,new Random(CampaignRuntime.mix(l.getSeed()^d.clock^id)),id,false);
        if(site==null){d.depotDue[s.zone]=d.clock+1200;d.setDirty();return false;}
        if(n!=null&&!n.blocks.isEmpty()){d.depotDue[s.zone]=d.clock+200;d.setDirty();return false;} // old depot wreck still being cleared
        if(n==null){n=new CampaignNode();n.id=id;n.faction=0;n.type="DEPOT";d.nodes.put(id,n);}
        CampaignRuntime.reset(l,d,n,s.zone,site,"DEPOT");n.reserve=0;
        all(l,"§c[战役] 敌方在 "+(s.zone+1)+" 区建立了工兵补给点（约 "+(int)site.x+", "+(int)site.z+"），准备夺回据点。摧毁它可以阻止夺回。");
        RadarAddonMod.LOGGER.info("Campaign depot {} built at {} for site {}",id,site,s.id);
        return true;
    }
    private static void retake(ServerLevel l,CampaignSavedData d,CampaignSite s,CampaignUnit engineer){
        CampaignNode n=d.nodes.get(s.node);
        if(n!=null&&n.disabled&&!n.blocks.isEmpty())return; // the wreck is still being cleared (CampaignBases.destroy leases its chunk): next second
        close(d,s);engineer.task="RETURN";
        if(n!=null&&n.disabled&&!n.nuked&&!CampaignNuke.ruined(d,s.pos.x,s.pos.z))CampaignRuntime.reset(l,d,n,s.zone,s.pos,s.nodeType);
        all(l,"§c[战役] 敌方工兵夺回了据点 #"+s.id+"，"+typeName(s.nodeType)+"节点在原址重建，"+(s.zone+1)+" 区控制范围恢复。");
        RadarAddonMod.LOGGER.info("Campaign site {} retaken; node {} rebuilt",s.id,s.node);
    }

    // ---------------- 视图 ----------------
    public static String status(CampaignSavedData d){
        if(d.sites.stream().noneMatch(CampaignSite::active))return "§7当前没有据点。";
        StringBuilder b=new StringBuilder();
        for(CampaignSite s:d.sites){if(!s.active())continue;b.append(b.length()>0?"\n":"").append("§e据点 #").append(s.id).append(" ").append(s.zone+1).append(" 区 (").append((int)s.pos.x).append(", ").append((int)s.pos.z).append(") ");
            if(s.state==CampaignSite.CONTESTED)b.append("争夺中 ").append(duration(s.hold)).append(" / ").append(duration(s.need)).append(s.waveGroup!=0?" · 轰炸机在途":" · 下一波 "+duration(Math.max(0,s.nextWave-d.clock)));
            else{CampaignNode depot=d.nodes.get(depotId(s.zone));b.append("§a已占领§e");
                b.append(depot!=null&&!depot.disabled?" · 敌方补给点 ("+(int)depot.pos.x+", "+(int)depot.pos.z+")":d.depotDue[s.zone]>0?" · 敌方补给点 "+duration(Math.max(0,d.depotDue[s.zone]-d.clock))+" 后建立":" · 无敌方补给点");
                if(s.engineer!=null)b.append(" · 工兵直升机在途").append(s.landing>0?" 着陆 "+duration(s.landing):"");}
            if(s.fast)b.append(" §d[快速测试]");}
        return b.toString();
    }
    static String typeName(String t){return switch(t){case "PAC"->"防空";case "RADAR"->"雷达站";case "COASTAL"->"岸舰导弹";case "DEPOT"->"工兵补给点";default->"";};}
    static String duration(long ticks){long s=Math.max(0,ticks/20);return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
    private static void all(ServerLevel l,String text){l.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text),false);}
}
