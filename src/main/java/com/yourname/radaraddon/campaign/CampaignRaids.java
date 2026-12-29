package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.deadlystrike.DsLittleBombBallistics;
import com.yourname.radaraddon.munition.BombBallistics;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 轰炸机编队空袭玩家基地（用户 10-19）。默认关；管理员在 /vsphys baseraid（或诊断台按钮）开关。
 * 开启后最多每 48 小时（墙钟）提出一次提案：目标 = 在线玩家的主世界重生点（床/重生锚）当作基地。
 * 提案必须管理员 /vsphys baseraid approve 批准，批准后全服公告具体攻击时间（30 分钟后），10 分钟/1 分钟再提醒；
 * 到点目标离线则推迟到其上线后 10 分钟，离线超过 24 小时作废。只有基地所在区块已加载（有人在附近）时炸弹才落地。
 */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CampaignRaids {
    public static final long INTERVAL_MS=48L*3600_000,LEAD_MS=30L*60_000,EXPIRE_MS=24L*3600_000,RETRY_MS=12L*3600_000,OFFLINE_GRACE_MS=24L*3600_000,LOGIN_LEAD_MS=10L*60_000;
    public static final long RAID_MAX_TICKS=36000;
    public static final int BOMBERS=3,ESCORTS=2,BOMBS=6,BOMB_GAP=8;
    public static final float BOMB_POWER=4f;
    public static final double BOMB_RADIUS=140;
    /** How far out a bomber starts predicting its bombs' fall (a 200 m release carries them a few hundred blocks). */
    static final double BOMB_LOOK=700;
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private CampaignRaids(){}

    /** 距上次空袭不足 48 小时不能再批准/提案。 */
    public static boolean intervalOpen(long now,long lastRaidMs){return lastRaidMs<=0||now-lastRaidMs>=INTERVAL_MS;}
    public static String clock(long ms){return TIME.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));}

    // ---- tick (every 20 ticks from CampaignRuntime) ----
    public static void tick(ServerLevel l,CampaignSavedData d){
        CampaignRaidState s=d.raid;long now=System.currentTimeMillis();
        if(s.launchedClock>=0){
            boolean any=false;for(CampaignUnit u:d.units.values())if(u.alive()&&u.group==s.group&&u.task.equals("RAID"))any=true;
            if(!any||d.clock-s.launchedClock>RAID_MAX_TICKS){for(CampaignUnit u:d.units.values())if(u.group==s.group&&u.task.equals("RAID"))u.task="RETURN";s.launchedClock=-1;d.setDirty();}
        }
        if(!s.enabled)return;
        if(s.target==null){if(s.launchedClock<0&&intervalOpen(now,s.lastRaidMs)&&now>=s.nextProposalMs)propose(l,d,null);return;}
        if(!s.approved){if(now-s.proposedMs>EXPIRE_MS){ops(l.getServer(),"§7[战役] 基地空袭提案 24 小时未批准，已作废。");s.clearPlan();s.nextProposalMs=now+RETRY_MS;d.setDirty();}return;}
        ServerPlayer p=l.getServer().getPlayerList().getPlayer(s.target);
        if(p==null){
            if(!s.waitingLogin&&now>=s.attackMs-60_000){s.waitingLogin=true;s.offlineSinceMs=now;all(l.getServer(),"§e[战役] "+s.targetName+" 不在线，对其基地的空袭推迟到其上线后 10 分钟。");d.setDirty();}
            if(s.waitingLogin&&now-s.offlineSinceMs>OFFLINE_GRACE_MS){all(l.getServer(),"§7[战役] "+s.targetName+" 离线超过 24 小时，本次基地空袭取消。");s.clearPlan();s.nextProposalMs=now+RETRY_MS;d.setDirty();}
            return;
        }
        if(s.waitingLogin){s.waitingLogin=false;s.attackMs=now+LOGIN_LEAD_MS;s.notified=0;announce(l.getServer(),s);d.setDirty();return;}
        // The attack time passed while the world was closed or the campaign paused: never launch without the 10-minute warning.
        if(now>=s.attackMs-60_000&&(s.notified&1)==0){s.attackMs=now+LOGIN_LEAD_MS;s.notified=0;announce(l.getServer(),s);d.setDirty();return;}
        long left=s.attackMs-now;
        if(left<=10*60_000&&(s.notified&1)==0){s.notified|=1;all(l.getServer(),"§c[战役] 10 分钟后（"+clock(s.attackMs)+"）敌方轰炸机空袭 "+s.targetName+" 的基地（"+(int)s.base.x+", "+(int)s.base.z+" 附近）。");d.setDirty();}
        if(left<=60_000&&(s.notified&2)==0){s.notified|=2;all(l.getServer(),"§c[战役] 1 分钟后敌方轰炸机编队起飞，目标 "+s.targetName+" 的基地。");d.setDirty();}
        if(now>=s.attackMs)launch(l,d,s,now);
    }

    private static void propose(ServerLevel l,CampaignSavedData d,ServerPlayer only){
        CampaignRaidState s=d.raid;long now=System.currentTimeMillis();List<ServerPlayer> pool=new ArrayList<>();
        for(ServerPlayer p:l.getServer().getPlayerList().getPlayers()){if(only!=null&&p!=only)continue;if(p.isSpectator()||(only==null&&p.isCreative()))continue;BlockPos bed=p.getRespawnPosition();if(bed!=null&&p.getRespawnDimension()==Level.OVERWORLD)pool.add(p);}
        if(pool.isEmpty()){s.nextProposalMs=now+3600_000;d.setDirty();return;}
        ServerPlayer p=pool.get(new Random(now).nextInt(pool.size()));BlockPos bed=p.getRespawnPosition();
        s.clearPlan();s.target=p.getUUID();s.targetName=p.getGameProfile().getName();s.base=new Vec3(bed.getX()+.5,bed.getY(),bed.getZ()+.5);s.proposedMs=now;d.setDirty();
        ops(l.getServer(),"§6[战役] 基地空袭提案：目标 "+s.targetName+"，基地（重生点）约 ("+bed.getX()+", "+bed.getZ()+")。/vsphys baseraid approve 批准（批准后 30 分钟出击）· /vsphys baseraid deny 否决；24 小时未批准作废。");
    }

    private static void announce(MinecraftServer server,CampaignRaidState s){
        all(server,"§c[战役] 敌方轰炸机编队将于 "+clock(s.attackMs)+"（服务器时间，约 "+Math.max(1,(s.attackMs-System.currentTimeMillis())/60_000)+" 分钟后）空袭 "+s.targetName+" 的基地（"+(int)s.base.x+", "+(int)s.base.z+" 附近）。/campaign raid 查看。");
    }

    private static void launch(ServerLevel l,CampaignSavedData d,CampaignRaidState s,long now){
        Vec3 base=s.base;CampaignNode from=d.nodes.values().stream().filter(n->!n.disabled).min(Comparator.comparingDouble(n->Math.hypot(n.pos.x-base.x,n.pos.z-base.z))).orElse(null);
        if(from==null){s.attackMs=now+10*60_000;s.notified=0;all(l.getServer(),"§e[战役] 敌方暂无可用节点，基地空袭推迟 10 分钟（"+clock(s.attackMs)+"）。");d.setDirty();return;}
        int group=(int)d.nextId;Vec3 dir=new Vec3(base.x-from.pos.x,0,base.z-from.pos.z);dir=dir.lengthSqr()<1?new Vec3(0,0,1):dir.normalize();
        // 轰炸机与护航都占同场名额（bomber_cap / fighter_cap）：只补空位；一架轰炸机都派不出就推迟 10 分钟。
        int bombers=Math.min(BOMBERS,CampaignRuntime.room(d,CampaignKind.BOMBER)),escorts=d.air.cycle.active()?Math.min(ESCORTS,CampaignRuntime.room(d,CampaignKind.FIGHTER)):0;
        if(bombers<=0){s.attackMs=now+10*60_000;s.notified=0;all(l.getServer(),"§e[战役] 敌方轰炸机都在执行任务，基地空袭推迟 10 分钟（"+clock(s.attackMs)+"）。");d.setDirty();return;}
        for(int i=0;i<bombers+escorts;i++){boolean bomber=i<bombers;CampaignKind k=bomber?CampaignKind.BOMBER:CampaignKind.FIGHTER;
            CampaignUnit u=CampaignRuntime.newUnit(d,from,k,from.pos.add((i-2)*50,(bomber?200:240)+i*6,0));
            if(bomber)u.blueprint=CampaignRuntime.BOMBER_RAID; // a land base: bombs, not torpedoes/mines/AGMs
            u.group=group;u.battleNode=from.id;u.reinforcement=true;u.task="RAID";u.hostile=s.target;u.lastKnown=base;u.lastSeen=d.clock;u.vel=dir.scale(k.speed);if(bomber)u.ammo=BOMBS;}
        double eta=Math.hypot(base.x-from.pos.x,base.z-from.pos.z)/CampaignKind.BOMBER.speed;
        all(l.getServer(),"§4[战役] 敌方轰炸机编队已起飞（"+bombers+" 架轰炸机 + "+escorts+" 架护航），目标 "+s.targetName+" 的基地，预计约 "+Math.round(eta/60)+" 分钟后抵达。");
        s.lastRaidMs=now;s.launchedClock=d.clock;s.group=group;s.clearPlan();s.nextProposalMs=now+INTERVAL_MS;d.setDirty();
    }

    /**
     * 空袭轰炸机每 tick 调用（虚拟与实体两路）：每 8 tick 看一次，预计落点在基地 140 格内就投一枚。
     * 用户 10-24："投下的炸弹是假的"——原来直接在机下地面 explode。现在真投本模组小航弹 LittlebombEntity（带机速，按
     * BombBallistics 预计落点提前投）；投放点或落点所在区块不跑实体时（附近没人，炸弹会悬在空中）才退回原来的地面爆炸。落点区块未加载则不投。
     */
    public static void overTarget(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.kind!=CampaignKind.BOMBER||!u.task.equals("RAID")||u.ammo<=0)return;
        if(u.air!=null&&(u.air.taxi()||!u.live()||u.shell||!u.air.approached||!CampaignCitySiege.besieged(u.air.town)))return;
        if(Math.floorMod(d.clock,BOMB_GAP)!=Math.floorMod(u.contact,BOMB_GAP))return;
        Vec3 base=u.lastKnown;if(Math.hypot(u.pos.x-base.x,u.pos.z-base.z)>BOMB_LOOK)return;
        BlockPos baseCol=BlockPos.containing(base.x,0,base.z);if(!CampaignChunks.loaded(l,baseCol))return;
        Vec3 from=releasePoint(l,u),v=u.vel.scale(.05);
        if(v.lengthSqr()>BombDropSafe.RELEASE_SPEED_CAP*BombDropSafe.RELEASE_SPEED_CAP)v=v.normalize().scale(BombDropSafe.RELEASE_SPEED_CAP);
        v=v.add(0,-DsLittleBombBallistics.EJECT_DOWN,0);
        int groundY=l.getHeight(Heightmap.Types.MOTION_BLOCKING,baseCol.getX(),baseCol.getZ());
        double[] hit=BombBallistics.impact(from.x,from.y,from.z,v.x,v.y,v.z,groundY,DsLittleBombBallistics.DRAG.k0,600);
        if(hit==null||Math.hypot(hit[0]-base.x,hit[1]-base.z)>BOMB_RADIUS)return;
        BlockPos column=BlockPos.containing(hit[0],0,hit[1]);if(!CampaignChunks.loaded(l,column))return;
        // A stronghold formation (CampaignFront, user 10-23) bombs without breaking terrain and, empty, flies on 800 blocks and vanishes.
        CampaignSite siege=CampaignFront.formationSite(d,u);
        if(!u.live()||!dropBomb(l,from,v,column,siege!=null)){
            if(u.air!=null)return; // no synthetic ground blast if the physical release failed // a virtual bomber has no hull to drop from: the old ground blast
            int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING,column.getX(),column.getZ());
            l.explode(null,column.getX()+.5,y+.5,column.getZ()+.5,BOMB_POWER,siege!=null?Level.ExplosionInteraction.NONE:Level.ExplosionInteraction.TNT);
        }
        if(siege!=null)CampaignFront.formationHit(l,siege);
        u.ammo--;if(u.ammo<=0){if(u.air!=null)AirRoute.egress(d,u);else if(siege!=null)CampaignFront.egress(u);else u.task="RETURN";}d.setDirty();
    }
    /** Just under the hull for a live bomber (its world bounds), a few blocks under the track for a virtual one. */
    static Vec3 releasePoint(ServerLevel l,CampaignUnit u){
        if(u.live()){Object ship=VsPhysics.shipById(l,u.shipId);net.minecraft.world.phys.AABB box=ship==null?null:VsPhysics.worldBounds(ship);
            if(box!=null&&box.inflate(2).contains(u.pos))return new Vec3(u.pos.x,box.minY-1.5,u.pos.z);}
        return u.pos.add(0,-4,0);
    }
    /** A real little bomb, falling with the bomber's speed; false when its chunks do not tick entities (it would hang in the air). */
    static boolean dropBomb(ServerLevel l,Vec3 from,Vec3 v,BlockPos impact,boolean noGrief){
        if(!l.isPositionEntityTicking(BlockPos.containing(from))||!l.isPositionEntityTicking(impact))return false;
        LittlebombEntity bomb=new LittlebombEntity(MianbaosModernwarfareModEntities.LITTLEBOMB.get(),l);
        McreatorArrow.of(bomb,20,5);
        bomb.setPos(from.x,from.y,from.z);bomb.setDeltaMovement(v);
        bomb.setYRot((float)Math.toDegrees(Math.atan2(v.x,v.z)));bomb.setXRot((float)Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z))));
        bomb.yRotO=bomb.getYRot();bomb.xRotO=bomb.getXRot();
        if(noGrief)bomb.getPersistentData().putBoolean(MiluStrikeOps.NBT_NOGRIEF,true); // WeaponDestruction then breaks no blocks
        return l.addFreshEntity(bomb);
    }

    // ---- commands (/vsphys baseraid ..., OP 3) ----
    public static String status(MinecraftServer server){
        CampaignSavedData d=CampaignSavedData.get(server.overworld());CampaignRaidState s=d.raid;long now=System.currentTimeMillis();
        StringBuilder b=new StringBuilder("§b[vsphys] 基地空袭 ").append(s.enabled?"§a开":"§7关").append("§b · 战役").append(d.enabled?"运行":"停用");
        b.append(" · 上次 ").append(s.lastRaidMs<=0?"无":clock(s.lastRaidMs));if(!intervalOpen(now,s.lastRaidMs))b.append("（冷却至 ").append(clock(s.lastRaidMs+INTERVAL_MS)).append("）");
        if(s.target!=null)b.append(s.approved?" · 已批准：":" · 待批准：").append(s.targetName).append(" (").append((int)s.base.x).append(", ").append((int)s.base.z).append(")").append(s.approved?" 攻击 "+clock(s.attackMs):"");
        if(s.launchedClock>=0)b.append(" · 编队在空");
        return b.append("  · /vsphys baseraid on|off|approve|deny|plan <玩家>").toString();
    }
    public static String setEnabled(MinecraftServer server,boolean on){
        CampaignSavedData d=CampaignSavedData.get(server.overworld());CampaignRaidState s=d.raid;
        if(!on&&s.target!=null){if(s.approved)all(server,"§a[战役] 对 "+s.targetName+" 基地的空袭已被管理员取消。");s.clearPlan();}
        s.enabled=on;d.setDirty();return (on?"§a基地空袭：开（每 48 小时最多一次，须批准）":"§e基地空袭：关")+(on&&!d.enabled?"§c（战役停用中：需 OP 执行 /campaign enable 才会发生）":"");
    }
    public static String toggle(MinecraftServer server){return setEnabled(server,!CampaignSavedData.get(server.overworld()).raid.enabled);}
    public static boolean enabled(MinecraftServer server){try{return CampaignSavedData.get(server.overworld()).raid.enabled;}catch(Throwable t){return false;}}
    public static String approve(MinecraftServer server){
        CampaignSavedData d=CampaignSavedData.get(server.overworld());CampaignRaidState s=d.raid;long now=System.currentTimeMillis();
        if(!s.enabled)return "§c基地空袭未开启";if(s.target==null)return "§e当前没有待批准的提案";if(s.approved)return "§e已批准，攻击时间 "+clock(s.attackMs);
        if(!intervalOpen(now,s.lastRaidMs))return "§c距上次空袭不足 48 小时（"+clock(s.lastRaidMs+INTERVAL_MS)+" 后可批准）";
        s.approved=true;s.attackMs=now+LEAD_MS;s.notified=0;d.setDirty();announce(server,s);return "§a已批准：攻击时间 "+clock(s.attackMs);
    }
    public static String deny(MinecraftServer server){
        CampaignSavedData d=CampaignSavedData.get(server.overworld());CampaignRaidState s=d.raid;if(s.target==null)return "§e当前没有提案";
        if(s.approved)all(server,"§a[战役] 对 "+s.targetName+" 基地的空袭已被管理员取消。");s.clearPlan();s.nextProposalMs=System.currentTimeMillis()+RETRY_MS;d.setDirty();return "§a已否决，12 小时后再提案";
    }
    public static String plan(MinecraftServer server,ServerPlayer target){
        ServerLevel l=server.overworld();CampaignSavedData d=CampaignSavedData.get(l);CampaignRaidState s=d.raid;
        if(!s.enabled)return "§c基地空袭未开启";if(s.approved)return "§e已有已批准的空袭，先 deny";
        if(target.getRespawnPosition()==null||target.getRespawnDimension()!=Level.OVERWORLD)return "§c该玩家在主世界没有重生点（床/重生锚），无法判定基地";
        propose(l,d,target);return s.target!=null?"§a已生成提案，/vsphys baseraid approve 批准":"§c生成失败";
    }
    /** /campaign raid：任何玩家可查已批准的空袭时间。 */
    public static String playerView(MinecraftServer server){
        CampaignRaidState s=CampaignSavedData.get(server.overworld()).raid;
        if(s.launchedClock>=0)return "§4敌方轰炸机编队正在空袭途中。";
        if(s.target==null||!s.approved)return "§7当前没有已批准的基地空袭。";
        return s.waitingLogin?"§e对 "+s.targetName+" 基地的空袭等待其上线（上线后 10 分钟）。":"§c敌方将于 "+clock(s.attackMs)+" 空袭 "+s.targetName+" 的基地（"+(int)s.base.x+", "+(int)s.base.z+" 附近）。";
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;var server=p.getServer();if(server==null)return;
        CampaignRaidState s=CampaignSavedData.get(server.overworld()).raid;if(s.target!=null&&s.approved&&!s.waitingLogin)p.sendSystemMessage(Component.literal(playerView(server)));
    }
    private static void all(MinecraftServer server,String text){server.getPlayerList().broadcastSystemMessage(Component.literal(text),false);}
    private static void ops(MinecraftServer server,String text){for(ServerPlayer p:server.getPlayerList().getPlayers())if(p.hasPermissions(2))p.sendSystemMessage(Component.literal(text));RadarAddonMod.LOGGER.info(text.replaceAll("§.",""));}
}
