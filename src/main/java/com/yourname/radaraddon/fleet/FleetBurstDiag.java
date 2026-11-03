package com.yourname.radaraddon.fleet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 舰载导弹（FleetCruisemissileEntity）起爆诊断（用户 10-20：P-15 打 AI 船不掉血不拆块，代码对比找不到分叉）。
 * 每发导弹的终点一行 INFO：在哪一步被拦下，或真正起爆时脚下的船、是不是 TAOV AI 船。只记录，不改任何结算。
 */
public final class FleetBurstDiag {
    private FleetBurstDiag(){}

    public static void gate(Entity e,Vec3 at,String gate){
        FleetRound r=FleetRound.of(e);
        // TC-1: BombexplodeProcedure also serves bread bombs / cruise missiles; their stops were silent (no FleetRound).
        if(r==null){if(e!=null&&!e.level().isClientSide())com.yourname.radaraddon.destruction.TerminalDiag.declined(e,"bomb_gate:"+gate,at);return;}
        if(e.level().isClientSide())return;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
            "[fleet-burst] %s id=%d age=%d stop=%s at=%s launchShip=%d",
            r,e.getId(),e.tickCount,gate,fmt(at),com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(e)));
    }

    public static void detonated(Entity e,Vec3 at,float he){
        FleetRound r=FleetRound.of(e);if(r==null||!(e.level() instanceof ServerLevel sl))return;
        long ship=com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl,net.minecraft.core.BlockPos.containing(at)));
        long near=0;double best=Double.MAX_VALUE;
        for(var s:com.yourname.radaraddon.vs2.VsShipCache.queryAround(sl,at,64,Double.NEGATIVE_INFINITY)){double d=s.pos().distanceToSqr(at);if(d<best){best=d;near=s.id();}}
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
            "[fleet-burst] %s id=%d age=%d DETONATE he=%.1f at=%s shipAt=%d(ai=%s) nearestShip=%d(ai=%s,%.0fm) launchShip=%d",
            r,e.getId(),e.tickCount,he,fmt(at),ship,com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(ship),
            near,com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(near),Math.sqrt(best),com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(e)));
    }

    /**
     * The blast point, or the round's own world position when the converted hit point is not where the round is
     * (a hit location in another ship's frame; user 10-21: pod GPS shots burst at y=1.15e7). Logged once per round.
     */
    public static Vec3 nearRound(Entity e,Vec3 p){
        if(p==null)return null;
        Vec3 self=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e);
        double gate=e.getDeltaMovement().length()*2+16;
        if(p.distanceToSqr(self)<=gate*gate)return p;
        gate(e,p,"hit_point_far");
        return self;
    }

    /** What an entity hit struck (class, its position), for the next frame problem. */
    public static void hit(Entity e,net.minecraft.world.phys.EntityHitResult h){
        FleetRound r=FleetRound.of(e);if(r==null||e.level().isClientSide()||h==null||h.getEntity()==null)return;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,"[fleet-burst] %s id=%d hit-entity %s at=%s round=%s",
            r,e.getId(),h.getEntity().getClass().getSimpleName(),fmt(h.getEntity().position()),fmt(e.position())));
    }

    /**
     * NavalWarhead refused a burst (user 11-02: R-37M "no damage", and neither a refusal nor a success left a line). One
     * throttled line per reason with the arming facts, so the next log says which guard held: arming time, launch-ship
     * voxels, drop fuse, distance from the spawn point.
     */
    public static void navalRefused(Entity e,Vec3 at,String why){
        if(e==null||e.level().isClientSide())return;
        long dropped=com.yourname.radaraddon.destruction.DiagThrottle.allow("naval:"+why);
        if(dropped<0)return;
        var n=e.getPersistentData();
        Vec3 spawn=new Vec3(n.getDouble(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_X),
            n.getDouble(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_Y),n.getDouble(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_Z));
        FleetRound r=FleetRound.of(e);
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
            "[fleet-burst] %s id=%d age=%d naval-refused=%s at=%s armTicks=%d dropProx=%s dud=%s bombFuse=%s inLaunchShip=%s late=%s spawnDist=%.1f launchShip=%d target=%d (+%d similar)",
            r==null?e.getType().toShortString():r.name(),e.getId(),e.tickCount,why,fmt(at),
            com.yourname.radaraddon.BreadMissileVsSafety.armingTicks(e),
            com.yourname.radaraddon.AamDropSafe.suppressProximity(e),com.yourname.radaraddon.AamDropSafe.isDud(e),
            com.yourname.radaraddon.BombDropSafe.inFuse(e),com.yourname.radaraddon.BreadMissileVsSafety.occupyingLaunchShip(e),
            n.getBoolean(com.yourname.radaraddon.BreadMissileVsSafety.NBT_CTX_LATE),
            n.contains(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_X)?e.position().distanceTo(spawn):-1.0,
            com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(e),targetOf(e),dropped));
    }

    /**
     * NavalWarhead burst for real. Air bursts that dose nothing get no [weapon-destruction] line (DestructionTrace), so
     * without this a good air burst and a refused one looked the same. Says whether the target hull was loaded / a
     * campaign unit: a burst at an unloaded hull has nothing to damage.
     */
    public static void navalDetonated(Entity e,Vec3 at,float blast,long airHit){
        FleetRound r=FleetRound.of(e);
        if(r==null||!(e.level() instanceof ServerLevel sl))return;
        long target=targetOf(e);
        boolean loaded=target>0&&com.yourname.radaraddon.vs2.VS2ReflectionHelper.getLoadedShipById(sl,target)!=null;
        boolean campaign=target>0&&com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl,target)!=null;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
            "[fleet-burst] %s id=%d age=%d NAVAL-DETONATE blast=%.1f at=%s airHit=%d target=%d(loaded=%s,campaign=%s) launchShip=%d",
            r,e.getId(),e.tickCount,blast,fmt(at),airHit,target,loaded,campaign,
            com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(e)));
    }

    private static long targetOf(Entity e){
        long t=e.getPersistentData().getLong("target_ship");
        return t!=0L?t:e.getPersistentData().getLong("ai_target_ship");
    }

    private static String fmt(Vec3 p){return p==null?"null":String.format(java.util.Locale.ROOT,"%.1f,%.1f,%.1f",p.x,p.y,p.z);}
}
