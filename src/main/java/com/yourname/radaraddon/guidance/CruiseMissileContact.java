package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.procedures.BombexplodeProcedure;
import com.yourname.radaraddon.destruction.ImpactSnapshots;
import com.yourname.radaraddon.destruction.RuntimeImpactFreeze;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Physical contact survives loss of guidance and the temporary VS empty-AABB pass.
 * Called only by the conventional cruise entity, after vanilla movement and before new steering.
 */
public final class CruiseMissileContact {
    private CruiseMissileContact() {}

    public static boolean afterMove(Entity missile, Vec3 from, Vec3 incident) {
        if (!(missile.level() instanceof ServerLevel level) || !missile.isAlive()
                || MunitionRuntime.managed(missile) || !BreadMissileVsSafety.isArmed(missile)) return false;
        Vec3 to = MunitionKinematics.worldPos(missile);
        // Do not raycast a shipyard warp, corrupt velocity, or a zero-length move.
        if (!finite(from) || !finite(to) || !finite(incident)) return false;
        double distance = from.distanceToSqr(to);
        if (distance < 1.0e-12 || distance > 64.0 * 64.0) return false;
        var hit = WorldShipRayClip.clip(level, from, to, BreadMissileVsSafety.launchShipId(missile));
        if (hit == null || hit.miss() || BreadMissileVsSafety.isOwnShipBlast(missile, hit.location())) return false;
        // Save incident velocity and the collision-time ship transform before moving to the contact.
        // Do not use WorldShipRayHit.toBlockHit(): its placeholder UP is not a measured face.
        ImpactSnapshots.putRuntime(missile, RuntimeImpactFreeze.freeze(
                level, incident, from, to, hit, level.getGameTime()));
        Vec3 p = hit.location();
        missile.setPos(p.x, p.y, p.z);
        BombexplodeProcedure.execute(level, p.x, p.y, p.z, missile);
        return !missile.isAlive();
    }

    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
}
