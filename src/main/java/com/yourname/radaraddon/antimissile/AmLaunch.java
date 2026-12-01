package com.yourname.radaraddon.antimissile;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Interceptor launch shared by the Sea Sparrow box and SeaRAM. The numbers are ApsFireControl.fireAtThreat's (the bread VLS
 * anti-missile launch): shoot speed 2.4, spread 0.4, damage 5, knockback 1, ship velocity stamped, APS sounds. Only the
 * spawn point / direction come from the launcher (tube mouth along the tube) instead of the VLS head. Top-level class.
 */
public final class AmLaunch {
    private AmLaunch() {}

    public static boolean spawn(ServerLevel level, AbstractArrow arrow, BlockPos launcher, Vec3 from, Vec3 dir) {
        if (level == null || arrow == null || from == null || dir == null || dir.lengthSqr() < 1e-6) return false;
        Vec3 d = dir.normalize();
        arrow.setPos(from.x, from.y, from.z);
        arrow.shoot(d.x, d.y, d.z, 2.4f, 0.4f);
        arrow.setSilent(true);
        arrow.setBaseDamage(5);
        arrow.setKnockback(1);
        RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, level, launcher);
        if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(level,launcher,arrow)) return false;
        level.playSound(null, launcher, MianbaosModernwarfareModSounds.APS_FIRE.get(), SoundSource.BLOCKS, 3.0f, 1.05f);
        level.playSound(null, launcher, MianbaosModernwarfareModSounds.MISSILELAUNCH.get(), SoundSource.BLOCKS, 4.0f, 0.9f);
        return true;
    }

    /**
     * Manual fire (redstone, FCR, CBC mount) has no ECS track: lock the nearest valid incoming threat the interceptor could
     * still seek from here. None = no launch, so a round is never wasted on empty sky.
     */
    @Nullable
    public static Entity nearestThreat(ServerLevel level, BlockPos launcher, Vec3 at, Entity interceptor) {
        long ownShip = com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, launcher));
        double reach = ApsInterceptorGuidance.MAX_SEEK_M * ApsInterceptorGuidance.rangeScale(interceptor);
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (var snap : ActiveMissileIndex.query(level, at, reach)) {
            Entity e = ActiveMissileIndex.resolve(level, snap.id());
            // Same own-ship / IFF / interceptor exclusions as the ECS and APS threat lists.
            if (!ApsInterceptorGuidance.isValidThreat(e) || com.yourname.radaraddon.combat.IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShip, at, e)) continue;
            double d = e.position().distanceToSqr(at);
            if (d < bestD && Math.sqrt(d) <= ApsInterceptorGuidance.seekRange(interceptor, e)) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    /** The threat an ECS command hands to the next launcher request on this thread (see AmPendingThreat). */
    @Nullable
    public static Entity lockFor(ServerLevel level, BlockPos launcher, Vec3 at, Entity interceptor) {
        Entity t = AmPendingThreat.peek();
        if (t != null && ApsInterceptorGuidance.isValidThreat(t) && t.position().distanceTo(at) <= ApsInterceptorGuidance.seekRange(interceptor, t)) return t;
        return t != null ? null : nearestThreat(level, launcher, at, interceptor);
    }
}
