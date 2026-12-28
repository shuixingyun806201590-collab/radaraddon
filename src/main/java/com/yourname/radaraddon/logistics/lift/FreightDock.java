package com.yourname.radaraddon.logistics.lift;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.ShipyardBand;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.wingman.LoyalWingmanLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** A missing carrier is never interpreted as a waypoint millions of blocks away in the shipyard. */
record FreightDock(Vec3 position, Vec3 velocity) {
    static FreightDock resolve(ServerLevel level, Vec3 point) {
        if (point == null || FarCoordEntityGuard.isLethalWorldPos(point.x, point.y, point.z)) return null;
        if (ordinary(level, point)) return new FreightDock(point, Vec3.ZERO);
        BlockPos anchor = BlockPos.containing(point);
        Object ship = VsPhysics.shipAt(level, anchor);
        if (ship == null || VsPhysics.knownElsewhere(level, ship)) return null;
        Vec3 world = LoyalWingmanLaunch.worldOrigin(ship, anchor);
        // Even-width pads can lie between blocks. Keep the exact centre and verify the VS transform.
        if (!ordinary(level, world) || !point.equals(Vec3.atBottomCenterOf(anchor))) {
            world = VsPhysics.pointToWorld(ship, point, false);
            if (!ordinary(level, world)) return null;
        }
        Vec3 velocity = VS2ReflectionHelper.getPointWorldVelocity(ship, world);
        if (velocity == null || !Double.isFinite(velocity.lengthSqr())) return null;
        return new FreightDock(world, velocity.scale(.05));
    }

    private static boolean ordinary(ServerLevel level, Vec3 point) {
        if (point == null || FarCoordEntityGuard.isLethalWorldPos(point.x, point.y, point.z)
                || Math.abs(point.x) >= 27_000_000 || Math.abs(point.z) >= 27_000_000) return false;
        BlockPos p = BlockPos.containing(point);
        return !ShipyardBand.maybeShipyardBlock(p.getX(), p.getZ()) || !VsPhysics.isShipyardBlock(level, p);
    }
}
