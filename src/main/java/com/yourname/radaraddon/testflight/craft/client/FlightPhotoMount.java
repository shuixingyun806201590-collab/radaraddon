package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/** The physical mount is in the craft's render transform, independent of the pilot's free yaw. */
final class FlightPhotoMount {
    private FlightPhotoMount() {}

    private static Vec3 right(Vec3 nose) { return new Vec3(-nose.z, 0, nose.x); }

    static double rightY(Object ship) {
        Vec3 wing = VsPhysics.directionToWorld(ship, right(CraftClient.nose()), true);
        return wing != null && Double.isFinite(wing.lengthSqr()) ? wing.normalize().y : 0;
    }

    static Vec3 position(Minecraft mc, Object ship, Vec3 origin, float pitch, float yaw, double mix) {
        if (mix <= 0 || ship == null) return origin;
        var box = VsPhysics.localBounds(ship);
        if (box == null) return origin;
        Vec3 center = box.getCenter();
        Vec3 pivot = VsPhysics.pointToWorld(ship, center, true);
        if (pivot == null || !Double.isFinite(pivot.lengthSqr())) return origin;
        Vec3 nose = CraftClient.nose(), wing = right(nose);
        double length = nose.x == 0 ? box.getZsize() : box.getXsize();
        double span = nose.x == 0 ? box.getXsize() : box.getZsize();
        // The lens is always beyond the nose and under the hull. Looking down only extends
        // the boom along local -Y; it never orbits the entire aircraft with the free camera.
        double down = .5 * box.getYsize() + FlightPhotoGimbal.clearance(pitch);
        Vec3 local = center.add(nose.scale(length * .5 + 1.25))
                .add(wing.scale(Math.min(3, span * .15))).add(0, -down, 0);
        Vec3 lens = VsPhysics.pointToWorld(ship, local, true);
        if (lens == null || !Double.isFinite(lens.lengthSqr())) return origin;
        Vec3 at = origin.lerp(lens, mix);
        // Route the third-person transition around the starboard wing instead of through the seat.
        if (mix < 1 && !mc.options.getCameraType().isFirstPerson()) {
            Vec3 side = VsPhysics.directionToWorld(ship, wing, true);
            if (side != null && Double.isFinite(side.lengthSqr())) {
                double arc = Math.min(42, span * .65 + 1) * Math.sin(Math.PI * mix);
                at = at.add(side.scale(arc));
            }
        }
        Vec3 limited = clip(mc, ship, pivot, at);
        if (limited != at && mix > .5) {
            // Near the ground a straight pullback can bury the lens inside the seat. Try
            // lowering from the nose instead, never bypassing the terrain test on either leg.
            Vec3 hinge = VsPhysics.pointToWorld(ship, local.add(0, down, 0), true);
            if (hinge != null && Double.isFinite(hinge.lengthSqr())) {
                Vec3 raised = at.add(hinge.subtract(lens).scale(2 * mix - 1));
                if (clip(mc, ship, pivot, raised) == raised) return clip(mc, ship, raised, at);
            }
        }
        return limited;
    }

    /** Returns the original endpoint by identity if the segment is clear. */
    private static Vec3 clip(Minecraft mc, Object ship, Vec3 from, Vec3 at) {
        var hit = RaycastUtilsKt.clipIncludeShips(mc.level,
                new ClipContext(from, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player),
                true, VsPhysics.shipId(ship));
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            double lengthToEye = from.distanceTo(at);
            if (lengthToEye > 1e-5) return from.lerp(at,
                    Math.min(1, Math.max(0, from.distanceTo(hit.getLocation()) - .3) / lengthToEye));
        }
        return at;
    }
}
