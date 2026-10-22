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
        FleetRound r=FleetRound.of(e);if(r==null||e.level().isClientSide())return;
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

    private static String fmt(Vec3 p){return p==null?"null":String.format(java.util.Locale.ROOT,"%.1f,%.1f,%.1f",p.x,p.y,p.z);}
}
