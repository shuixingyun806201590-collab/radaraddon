package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.FlightPhotoWeapons;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/** Local boom positions use the aircraft's render transform, never the free camera yaw. */
final class FlightPhotoMount {
    private static final int LEFT = -1, BELLY = 0, RIGHT = 1;
    private static final double CENTER_BAND = .22;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private int station = LEFT, sampleTick;
    private long carrier;
    private double shoulder, belly, fromShoulder, fromBelly, elapsed;
    private boolean initialized, compose;
    private Vec3 forward;
    private double neutralYaw, neutralPitch;

    void reset() {
        carrier = 0;
        initialized = compose = false;
        forward = null;
        station = LEFT;
        shoulder = belly = fromShoulder = fromBelly = elapsed = 0;
    }

    String label() { return station == BELLY ? "BELLY / C" : station == RIGHT ? "WING / R" : "WING / L"; }
    Vec3 forward() { return forward; }

    static int classify(double lat, double halfSpan) {
        if (lat < -CENTER_BAND * halfSpan) return LEFT;
        if (lat > CENTER_BAND * halfSpan) return RIGHT;
        return BELLY;
    }

    private static int selected(Vec3 center, Vec3 right, double halfSpan) {
        var rack = FlightPhotoWeapons.selected(); // Current aircraft and loaded slot checked by the shared selector.
        if (rack == null || !rack.loaded() || rack.rackPos() == null) return LEFT;
        Vec3 offset = Vec3.atCenterOf(rack.rackPos()).subtract(center);
        return classify(offset.dot(right), halfSpan);
    }

    void compose(FlightPhotoGimbal gimbal, boolean tracking) {
        if (compose && !tracking) gimbal.reframe(neutralYaw, neutralPitch, System.nanoTime());
        compose = false;
    }

    static Vec3 right(Vec3 fwd) { return fwd.cross(UP).normalize(); }

    static double rightY(Object ship) {
        Vec3 wing = VsPhysics.directionToWorld(ship, right(CraftClient.nose()), true);
        return wing != null && Double.isFinite(wing.lengthSqr()) ? wing.normalize().y : 0;
    }

    Vec3 position(Minecraft mc, Object ship, Vec3 origin, float pitch, double mix, double dt, boolean selected) {
        if (mix <= 0 || ship == null || mc.player == null) { reset(); return origin; }
        var box = VsPhysics.localBounds(ship);
        if (box == null) { reset(); return origin; }
        Vec3 center = box.getCenter();
        Vec3 pivot = VsPhysics.pointToWorld(ship, center, true);
        Vec3 nose = CraftClient.nose(), wing = right(nose);
        Vec3 heading = VsPhysics.directionToWorld(ship, nose, true);
        if (pivot == null || !Double.isFinite(pivot.lengthSqr()) || heading == null
                || !Double.isFinite(heading.lengthSqr()) || heading.lengthSqr() < 1e-10) { reset(); return origin; }
        forward = heading.normalize();
        double halfLength = .5 * (nose.x == 0 ? box.getZsize() : box.getXsize());
        double halfSpan = .5 * (nose.x == 0 ? box.getXsize() : box.getZsize());
        double tail = 1.42 * halfLength + 1.3, lateral = .30 * halfSpan + .65;
        long id = VsPhysics.shipId(ship);
        boolean fresh = !initialized || carrier != id;
        if (fresh || selected && sampleTick != mc.player.tickCount) {
            sampleTick = mc.player.tickCount;
            int next = selected(center, wing, halfSpan);
            if (fresh || station != next) {
                initialized = true;
                carrier = id;
                station = next;
                // Both the rack and the camera use signed distance along aircraft right.
                fromShoulder = fresh ? next : shoulder;
                fromBelly = fresh ? (next == BELLY ? 1 : 0) : belly;
                elapsed = 0;
                // Look from the same-side boom towards the wing, including aircraft bank.
                Vec3 aim = VsPhysics.directionToWorld(ship,
                        nose.scale(tail).add(wing.scale(next * (.72 * halfSpan - lateral))), true);
                if (aim == null || !Double.isFinite(aim.lengthSqr()) || aim.lengthSqr() < 1e-10) aim = forward;
                neutralYaw = Math.toDegrees(Math.atan2(-aim.x, aim.z));
                double inclination = Math.toDegrees(Math.atan2(-aim.y, Math.hypot(aim.x, aim.z)));
                neutralPitch = next == BELLY ? 34 : inclination + 5;
                compose = selected;
            }
        }
        elapsed += dt;
        double u = FlightPhotoMotion.armBlend(elapsed);
        shoulder = fromShoulder + (station - fromShoulder) * u;
        belly = fromBelly + ((station == BELLY ? 1 : 0) - fromBelly) * u;
        // First descend behind the tail, then move forward under the belly. The reverse path
        // clears the landing gear before the boom rises, including during rapid reversals.
        double down = .5 * box.getYsize() + 1 + FlightPhotoGimbal.clearance(pitch);
        double up = .5 * box.getYsize() + .8 + .09 * halfSpan;
        double height = up - (up + down) * smooth(belly / .60);
        double aft = tail * (1 - smooth((belly - .60) / .40));
        Vec3 local = center.add(nose.scale(-aft)).add(wing.scale(lateral * shoulder)).add(0, height, 0);
        Vec3 lens = VsPhysics.pointToWorld(ship, local, true);
        if (lens == null || !Double.isFinite(lens.lengthSqr())) { reset(); return origin; }
        Vec3 at = origin.lerp(lens, mix);
        if (mix < 1 && belly > 0 && !mc.options.getCameraType().isFirstPerson()) {
            // Clear the tail on entry without bending a centreline view toward the right wing.
            double arc = Math.min(42, halfLength * 1.3 + 1) * Math.sin(Math.PI * mix) * belly;
            at = at.subtract(forward.scale(arc));
        }
        Vec3 limited = clip(mc, ship, pivot, at);
        if (limited != at && mix > .5 && height < 0) {
            // Near the ground a straight pullback can bury the lens inside the seat. Try
            // lowering from a level boom, never bypassing the terrain test on either leg.
            Vec3 hinge = VsPhysics.pointToWorld(ship, local.add(0, -height, 0), true);
            if (hinge != null && Double.isFinite(hinge.lengthSqr())) {
                Vec3 raised = at.add(hinge.subtract(lens).scale(2 * mix - 1));
                if (clip(mc, ship, pivot, raised) == raised) return clip(mc, ship, raised, at);
            }
        }
        return limited;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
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
