package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Presentation only. Aircraft shots use positive IDs, so turret contacts cannot cut their traces. */
public final class DualCannonFx {
    private DualCannonFx() {}

    public static void fire(ServerLevel level, int id, boolean gl, Vec3 local, Vec3 tip, Vec3 axis, Vec3 right,
                            Vec3 velocity, Vec3 inherited, long ship) {
        var gun = gl ? AircraftCannonProfile.SINGLE_20 : AircraftCannonProfile.HMG_127;
        var anchor = new ShipAnchorPoint(ship, local.x, local.y, local.z, tip.x, tip.y, tip.z);
        Vec3 drift = inherited == null ? Vec3.ZERO : inherited.scale(.05);
        if (!gl) {
            var trace = new CannonTracePacket.Trace(id | Integer.MIN_VALUE, tip, velocity.scale(.05),
                    CannonAmmo.API, true, RcwsBallistics.DUAL_MG.lifeTicks());
            new CannonTracePacket(level.dimension().location(), gun, List.of(trace), level.getGameTime()).broadcast(level);
        }
        if (right != null && right.lengthSqr() > 1e-8)
            new CannonFxPacket(gun, false, anchor, axis, right.normalize(), drift, ship, 1).broadcast(level);
    }

    public static void impact(ServerLevel level, int id, boolean gl, long ship, Vec3 at, Vec3 velocity,
                              WorldShipRayHit hit, HitSfxMaterial material) {
        Vec3 dir = velocity.normalize();
        Vec3 face = null;
        var point = ShipAnchorPoint.world(at.x, at.y, at.z);
        if (hit != null && hit.blockPos() != null) {
            Vec3 local = ShipAnchor.storagePoint(level, hit.shipId(), at);
            face = HitSfxService.faceNormal(level, local, hit.blockPos(), dir);
            if (hit.shipId() > 0) {
                point = ShipAnchor.at(level, local);
                Object target = VsPhysics.loadedShipById(level, hit.shipId());
                if (face != null && target != null) face = VsPhysics.directionToWorld(target, face, false);
            }
        }
        if (face == null) face = dir.scale(-1);
        var gun = gl ? AircraftCannonProfile.SINGLE_30 : AircraftCannonProfile.HMG_127;
        var ammo = gl ? CannonAmmo.HEI : CannonAmmo.APDS;
        var kind = material == HitSfxMaterial.STEEL ? HitSfxKind.NONPEN : HitSfxKind.SURFACE;
        new CannonHitPacket(level.dimension().location(), id | Integer.MIN_VALUE, gun, ammo, ship, point, kind,
                material == null ? HitSfxMaterial.EARTH : material, dir, face, CannonImpact.burst(ammo, false, false),
                true, true, 0).broadcast(level);
    }
}
