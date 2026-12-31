package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Server-owned identity; representation IDs may change but this UUID and contact ID never do. */
public final class CampaignUnit {
    AirMission air;
    transient FrontHelicopters heliLayer;
    transient double tickCannon;
    public final UUID id;
    transient Vec3 regionGoal;
    transient com.yourname.radaraddon.ai.tac.HeliRoute airRoute;
    transient Vec3 airLeg;
    transient CampaignFlightClearance flightClearance;
    transient long airRefresh;
    transient long pilotReturnFirst=-1, pilotReturnLast=-1;
    public final long contact;
    public final int node,faction;
    public final CampaignKind kind;
    transient double farHeading;
    transient long farVerifiedShip;
    // A missing outer row changes a ship's AABB. Keep the original blueprint transform across reloads.
    long farOriginShip,farOrigin;
    public Vec3 pos,vel=Vec3.ZERO,lastKnown=Vec3.ZERO;
    public String blueprint="default:noxes",task="PATROL",representation="VIRTUAL",diagnostic="";
    public long shipId,generation=1,farSince=-1,lastSeen,born,lastThreat=-1000,restartAfter;
    int supportTown=-1,supportBase=-1;
    long supportUntil,supportExit;
    boolean heavyLoss,dropped;
    public double hp,fuel=3600,skill=.5;
    public int ammo=4,decoys=12,group,battleNode;
    /** 巡逻航线：0 绕家盘旋（舰艇/旧档），1 沿控制区边界，2 节点之间；leg 为当前航点序号。 */
    public int route,leg;
    public Vec3 home=Vec3.ZERO;
    public org.joml.Quaterniond rotation=new org.joml.Quaterniond();
    public boolean pausedHeld,loadoutKnown;
    /** 静态壳（CampaignShell）：live 但为 static，位置由战役计算并逐 tick 传送。存档：重启后船仍是 static，要接着当壳。 */
    public boolean shell;
    /** 战斗机记录壳阶段已发中距弹；战线武直记录已发近程弹，换回实船不补弹。 */
    public int bvr;
    public boolean destroyed,settled,radiating=true,reinforcement,retired;
    /** The stronghold's named ace (CampaignAce): scripted figures, twice the hit points, three times the bounty. */
    public boolean ace;
    public UUID hostile;
    public long damageTick=-1;public double tickBlocks,tickMass;public int hullBlocks=100;
    /** lastHit: campaign clock of the last damage report. endedAt: when a dead unit was first seen without a ship (pruning). missingSince: transient reconcile timer. */
    public long lastHit=-1000,endedAt=-1,missingSince=-1;
    /** 真正看到 hostile 的时刻（不存档）：lastSeen 在"被打了先去查看"时也会刷新，火控/数据链/放手给 TAOV 只认这个。 */
    public long trackSeen=-100000;
    // Each emitting station owns its measurements. No cross-node/Tor sharing or world references.
    java.util.LinkedHashMap<Long, CampaignSamRadar.Channel> samChannels;
    /** 待发射弹交给发射架动画的时刻（不存档）：发射架实体不 tick 时超时改走逻辑发射。 */
    public long pendingAt;
    /** 实体化失败退避（不存档）：下次再试的时刻、连续失败次数。 */
    public long spawnRetryAt;public int spawnFails;
    transient long assemblyUntil = -1;
    transient CampaignFlightRuntime flightRuntime;
    transient CampaignAirframe pendingFrame;
    /** 等出生区块加载（不存档）：到这个时刻前虚拟单位原地停住、每半秒续租重试；-1 = 没在等。 */
    public long spawnHoldUntil=-1;
    /** 虚拟舰艇在未加载区块的水深判定缓存（不存档）。 */
    public long seaCheckAt=-1000;public boolean seaOk;
    /** 战役在替 TAOV 原生空战 AI 驾驶（已静音），放手时要恢复（不存档）。 */
    public boolean taovMuted;
    /** 虚拟飞机在未加载区块上空的地表高度（生成器探测缓存，不存档）。 */
    public double airFloor;
    /** GV-5 地面 AI 坦克（CampaignGroundTanks，可选键，0 = 无）：gvTel = 实体化坦克炮塔 TEL 的船坞坐标（BlockPos.asLong，读档后重新接管火控用）；
     *  gvBuild = 正在建造、还没交给本单位的船号（中途停服后读档删掉这条半成品）。 */
    public long gvTel,gvBuild;
    /** Newly ordered automatic armor reserves its roster slot while the IL-76 is en route.
     * Older saves and vehicles returning from virtual travel are already on the ground. */
    public boolean awaitingLift;
    /** Guard APS budget follows this identity through virtual travel; -1 means an older unit has not been observed yet. */
    public int guardApsRemaining=-1;
    /** PL-016 S5: a town defender's sector (CampaignSiegeTanks; -1 = not a defender). Optional key "siegeSector". */
    public int siegeSector=-1;
    public CompoundTag pending=new CompoundTag();
    public final Map<UUID,Double> damage=new LinkedHashMap<>();
    public CampaignUnit(UUID id,long contact,int node,int faction,CampaignKind kind,Vec3 pos){
        // Historical named saves share the old block tag. Never put it into the live unit ledger.
        if(kind==CampaignKind.T72)kind=CampaignKind.ARMOR;
        this.id=id;this.contact=contact;this.node=node;this.faction=faction;this.kind=kind;this.pos=pos;this.home=pos;this.battleNode=node;hp=kind.hp;
        ammo=kind==CampaignKind.PAC3?16:kind==CampaignKind.ASM?ASM_ROUNDS:kind==CampaignKind.TOR?CampaignVehicles.TOR_CELLS:4;
    }
    public static final int ASM_ROUNDS=2;
    public boolean alive(){return !destroyed&&!retired&&hp>0;}
    /**
     * 还能打（用户 10-19：导弹打完就不再攻击、从不用炮）：ammo 只数导弹/炸弹。战役战斗机（noxes，CBC 速射炮）、直升机（rseji，TAOV 机枪）和舰艇（xgetl，重型机炮）
     * 打完导弹仍可交给 TAOV 用炮打；轰炸机炸弹投完返航，机炮只自卫（CampaignBodies.permits）。
     */
    public boolean armed(){return ammo>0||kind==CampaignKind.FIGHTER||kind==CampaignKind.SHIP||kind==CampaignKind.HELI;}
    public boolean live(){return shipId>0&&representation.equals("LIVE");}
    /** Observation may consume or cap the four-round magazine, never refill the same campaign vehicle. */
    public int keepGuardApsBudget(int observed){
        int available=Math.max(0,Math.min(4,observed));
        guardApsRemaining=guardApsRemaining<0?available:Math.min(Math.max(0,Math.min(4,guardApsRemaining)),available);
        return guardApsRemaining;
    }
    public CompoundTag save(){
        CompoundTag t=new CompoundTag();if(air!=null)t.put("airportOrder",air.save());t.putUUID("id",id);t.putLong("contact",contact);t.putInt("node",node);t.putInt("faction",faction);t.putString("kind",kind.name());
        t.putDouble("qx",rotation.x);t.putDouble("qy",rotation.y);t.putDouble("qz",rotation.z);t.putDouble("qw",rotation.w);t.putInt("hullBlocks",hullBlocks);t.putInt("battleNode",battleNode);vector(t,"home",home);vector(t,"p",pos);vector(t,"v",vel);vector(t,"known",lastKnown);
        t.putString("blueprint",blueprint);t.putString("task",task);t.putString("representation",representation);t.putString("diagnostic",diagnostic);
        if(farOriginShip>0){t.putLong("farOriginShip",farOriginShip);t.putLong("farOrigin",farOrigin);}
        t.putLong("ship",shipId);t.putLong("generation",generation);t.putLong("far",farSince);t.putLong("seen",lastSeen);t.putLong("born",born);t.putLong("threat",lastThreat);t.putLong("restart",restartAfter);
        if(supportTown>=0){
            t.putInt("supportTown",supportTown);t.putInt("supportBase",supportBase);
            t.putLong("supportUntil",supportUntil);t.putLong("supportExit",supportExit);
        }
        if(dropped)t.putBoolean("cityDrop",true);
        if(heavyLoss)t.putBoolean("heavyLoss",true);
        t.putDouble("hp",hp);t.putDouble("fuel",fuel);t.putDouble("skill",skill);t.putInt("ammo",ammo);t.putInt("decoys",decoys);t.putInt("group",group);t.putInt("route",route);t.putInt("leg",leg);
        if(ace)t.putBoolean("ace",true);t.putBoolean("loadoutKnown",loadoutKnown);t.putBoolean("shell",shell);t.putInt("bvr",bvr);t.putBoolean("pausedHeld",pausedHeld);t.putBoolean("destroyed",destroyed);t.putBoolean("settled",settled);t.putBoolean("radiating",radiating);t.putBoolean("reinforcement",reinforcement);t.putBoolean("retired",retired);t.putLong("hit",lastHit);t.putLong("ended",endedAt);
        if(awaitingLift)t.putBoolean("awaitingLift",true);
        // Legacy "hull" snapshots are no longer written: every materialization spawns from the TAOV template.
        if(hostile!=null)t.putUUID("hostile",hostile);t.put("pending",pending.copy());if(gvTel!=0)t.putLong("gvTel",gvTel);if(gvBuild!=0)t.putLong("gvBuild",gvBuild);if(siegeSector>=0)t.putInt("siegeSector",siegeSector);
        if(guardApsRemaining>=0)t.putInt("guardApsRemaining",Math.min(4,guardApsRemaining));
        ListTag shares=new ListTag();damage.forEach((who,value)->{CompoundTag s=new CompoundTag();s.putUUID("who",who);s.putDouble("damage",value);shares.add(s);});t.put("damage",shares);return t;
    }
    public static CampaignUnit load(CompoundTag t){
        CampaignUnit u=new CampaignUnit(t.getUUID("id"),t.getLong("contact"),t.getInt("node"),t.getInt("faction"),CampaignKind.valueOf(t.getString("kind")),vector(t,"p"));
        if(t.contains("qw")){u.rotation.set(t.getDouble("qx"),t.getDouble("qy"),t.getDouble("qz"),t.getDouble("qw"));if(!Double.isFinite(u.rotation.lengthSquared())||u.rotation.lengthSquared()<.01)throw new IllegalArgumentException("Invalid pose");u.rotation.normalize();}
        u.hullBlocks=Math.max(100,t.getInt("hullBlocks"));u.battleNode=t.contains("battleNode")?t.getInt("battleNode"):u.node;u.home=t.contains("homex")?vector(t,"home"):u.pos;u.vel=vector(t,"v");u.lastKnown=vector(t,"known");u.blueprint=t.getString("blueprint");u.task=t.getString("task");u.representation=t.getString("representation");u.diagnostic=t.getString("diagnostic");
        u.shipId=t.getLong("ship");u.generation=t.getLong("generation");u.farSince=t.getLong("far");u.lastSeen=t.getLong("seen");u.born=t.getLong("born");u.lastThreat=t.getLong("threat");u.restartAfter=t.getLong("restart");
        if(t.contains("supportTown") && PatrolAir.jet(u.blueprint) && u.kind==CampaignKind.FIGHTER){
            int slot=t.getInt("supportTown");
            if(slot>=0 && slot<CampaignCityData.SLOTS){
                u.supportTown=slot;u.supportBase=t.getInt("supportBase");
                u.supportUntil=t.getLong("supportUntil");u.supportExit=t.getLong("supportExit");
            }
        }
        u.dropped=t.getBoolean("cityDrop");
        u.heavyLoss=t.getBoolean("heavyLoss");
        u.hp=t.getDouble("hp");u.fuel=t.getDouble("fuel");u.skill=t.getDouble("skill");u.ammo=t.getInt("ammo");if(CampaignPacCycle.launcher(u.kind))u.ammo=Math.min(CampaignPacCycle.capacity(u.kind),u.ammo);u.decoys=t.getInt("decoys");u.group=t.getInt("group");u.route=t.getInt("route");u.leg=t.getInt("leg");if(u.route<0||u.route>2)u.route=0;
        if(t.contains("airportOrder",10))u.air=AirMission.read(t.getCompound("airportOrder"));
        u.awaitingLift=u.kind==CampaignKind.ARMOR && t.getBoolean("awaitingLift") && u.shipId==0 && !CityDefense.IFV.equals(u.blueprint) && !CityDefense.S50.equals(u.blueprint) && !CityDefense.N1000.equals(u.blueprint);
        // Migrate only the pending orders from before armor manifests carried a model.
        if(u.awaitingLift && !CityDefense.N54.equals(u.blueprint) && !CityDefense.Z90.equals(u.blueprint))
            u.blueprint=CityDefense.N90;
        u.ace=t.getBoolean("ace");u.loadoutKnown=t.getBoolean("loadoutKnown");u.shell=t.getBoolean("shell");u.bvr=Math.max(0,t.getInt("bvr"));u.pausedHeld=t.getBoolean("pausedHeld");u.destroyed=t.getBoolean("destroyed");u.settled=t.getBoolean("settled");u.radiating=t.getBoolean("radiating");u.reinforcement=t.getBoolean("reinforcement");u.retired=t.getBoolean("retired");u.lastHit=t.contains("hit")?t.getLong("hit"):-1000;u.endedAt=t.contains("ended")?t.getLong("ended"):-1;
        u.farOriginShip=t.getLong("farOriginShip");u.farOrigin=t.getLong("farOrigin");
        if(t.hasUUID("hostile"))u.hostile=t.getUUID("hostile");u.pending=t.getCompound("pending").copy();u.gvTel=t.getLong("gvTel");u.gvBuild=t.getLong("gvBuild");u.siegeSector=t.contains("siegeSector")?t.getInt("siegeSector"):-1; // a schema-1 "hull" key is ignored
        if(t.contains("guardApsRemaining",Tag.TAG_INT))u.guardApsRemaining=Math.max(0,Math.min(4,t.getInt("guardApsRemaining")));
        for(Tag tag:t.getList("damage",Tag.TAG_COMPOUND)){CompoundTag s=(CompoundTag)tag;double amount=s.getDouble("damage");if(!Double.isFinite(amount)||amount<0)throw new IllegalArgumentException("Invalid contribution");u.damage.put(s.getUUID("who"),amount);}
        if(u.node<0||u.faction<0||u.faction>=4||!Double.isFinite(u.home.lengthSqr())||!Double.isFinite(u.hp)||u.hp<0||!Double.isFinite(u.fuel)||u.fuel<0||!Double.isFinite(u.skill)||u.skill<0||u.skill>1||u.ammo<0||u.decoys<0||!Double.isFinite(u.pos.lengthSqr())||!Double.isFinite(u.vel.lengthSqr())||!Double.isFinite(u.lastKnown.lengthSqr()))throw new IllegalArgumentException("Invalid campaign unit");return u;
    }
    public static void vector(CompoundTag t,String p,Vec3 v){t.putDouble(p+"x",v.x);t.putDouble(p+"y",v.y);t.putDouble(p+"z",v.z);}
    public static Vec3 vector(CompoundTag t,String p){return new Vec3(t.getDouble(p+"x"),t.getDouble(p+"y"),t.getDouble(p+"z"));}
}
