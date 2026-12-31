package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.FlightPhotoWeapons;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/** The wing boom orbits the rendered hull without constraining the pilot's sight. */
final class FlightPhotoMount {
    private static final int LEFT = -1, BELLY = 0, RIGHT = 1, AUTO = 0;
    private static final double CENTER_BAND = .22;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private int station = LEFT, sampleTick, manualSide;
    private long carrier;
    private double sideSign, belly, fromSide, fromBelly, elapsed;
    private double elevation, swing;
    private boolean initialized, compose, switchPending, sliding;
    private Vec3 forward;
    private double neutralYaw, neutralPitch;

    void reset() {
        carrier = 0;
        initialized = compose = false;
        forward = null;
        station = LEFT;
        manualSide = AUTO;
        switchPending = sliding = false;
        sideSign = belly = fromSide = fromBelly = elapsed = 0;
    }

    // Resolve the first press against the actual rack, even before the first camera frame.
    void switchSide() { switchPending = !switchPending; }
    boolean sliding() { return sliding; }

    String label() { return station == BELLY ? "BELLY / C" : station == RIGHT ? "WING / R" : "WING / L"; }
    Vec3 forward() { return forward; }

    static int classify(double lat, double halfSpan) {
        if (lat < -CENTER_BAND * halfSpan) return LEFT;
        if (lat > CENTER_BAND * halfSpan) return RIGHT;
        return BELLY;
    }

    private static int selected(Vec3 center, Vec3 right, double halfSpan) {
        var rack = FlightPhotoWeapons.selected(); // Current aircraft and loaded slot checked by the shared selector.
        if (rack == null && com.yourname.radaraddon.client.eo.FlightPhotoSource.turret(Minecraft.getInstance()) != null)
            return BELLY;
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
        if (ship == null || mc.player == null) { reset(); return origin; }
        if (mix <= 0) {
            initialized = compose = sliding = false;
            forward = null;
            return origin;
        }
        var box = VsPhysics.localBounds(ship);
        if (box == null) { reset(); return origin; }
        Vec3 center = box.getCenter();
        Vec3 pivot = VsPhysics.pointToWorld(ship, center, true);
        Vec3 nose = CraftClient.nose(), wing = right(nose);
        Vec3 heading = VsPhysics.directionToWorld(ship, nose, true);
        if (pivot == null || !Double.isFinite(pivot.lengthSqr()) || heading == null
                || !Double.isFinite(heading.lengthSqr()) || heading.lengthSqr() < 1e-10) { reset(); return origin; }
        long id = VsPhysics.shipId(ship);
        if (carrier != 0 && carrier != id) reset();
        forward = heading.normalize();
        double halfLength = .5 * (nose.x == 0 ? box.getZsize() : box.getXsize());
        double halfSpan = .5 * (nose.x == 0 ? box.getXsize() : box.getZsize());
        double tail = 1.8 * halfLength + 2, lateral = halfSpan + 2;
        double up = .5 * box.getYsize() + 1.6 + .14 * halfSpan;
        double base = Math.atan2(up, tail);
        double inset = lateral - .72 * halfSpan;
        boolean fresh = !initialized || carrier != id;
        if (fresh) { elevation = base; swing = 0; }
        if (fresh || manualSide == AUTO && selected && sampleTick != mc.player.tickCount) {
            sampleTick = mc.player.tickCount;
            int next = manualSide != AUTO ? manualSide : selected(center, wing, halfSpan);
            if (fresh || station != next) {
                initialized = true;
                carrier = id;
                station = next;
                // Both the rack and the camera use signed distance along aircraft right.
                fromSide = fresh ? next : sideSign;
                fromBelly = fresh ? (next == BELLY ? 1 : 0) : belly;
                if (fresh) { sideSign = fromSide; belly = fromBelly; }
                elapsed = 0;
                // Keep the original wing framing so the sight need not point through the fuselage.
                Vec3 aim = VsPhysics.directionToWorld(ship,
                        nose.scale(tail).add(wing.scale(-next * inset)).add(0, next == BELLY ? 0 : -up, 0), true);
                if (aim == null || !Double.isFinite(aim.lengthSqr()) || aim.lengthSqr() < 1e-10) aim = forward;
                neutralYaw = Math.toDegrees(Math.atan2(-aim.x, aim.z));
                double inclination = Math.toDegrees(Math.atan2(-aim.y, Math.hypot(aim.x, aim.z)));
                neutralPitch = next == BELLY ? 34 : inclination;
                compose = selected;
            }
        }
        if (switchPending) {
            switchPending = false;
            // Start from the rendered position on quick reversals. Do not reframe the gimbal.
            manualSide = station = station == RIGHT ? LEFT : RIGHT;
            fromSide = sideSign;
            fromBelly = belly;
            elapsed = 0;
            compose = false;
        }
        sliding = manualSide != AUTO && (sideSign != station || belly != 0);
        elapsed += dt;
        double u = manualSide == AUTO ? FlightPhotoMotion.armBlend(elapsed) : FlightPhotoMotion.sideBlend(elapsed);
        sideSign = u >= 1 ? station : fromSide + (station - fromSide) * u;
        double targetBelly = station == BELLY ? 1 : 0;
        belly = u >= 1 ? targetBelly : fromBelly + (targetBelly - fromBelly) * u;
        // Polar axis along the wing. Constrain only the boom, never the sight.
        double radius = Math.hypot(lateral, Math.hypot(tail, up));
        double minimum = Math.asin(lateral / radius);
        if (!fresh && station != BELLY && selected && dt > 0) {
            Vec3 look = VsPhysics.directionToLocal(ship, Vec3.directionFromRotation(pitch, CraftClient.photoYaw()), true);
            if (look != null && Double.isFinite(look.lengthSqr()) && look.lengthSqr() > 1e-8) {
                look = look.normalize();
                double a = -Math.expm1(-dt / .12);
                double side = Math.asin(Math.min(1, Math.max(0, -(sliding ? sideSign : station) * look.dot(wing))));
                double neutral = Math.atan2(inset, Math.hypot(tail, up));
                double extra = Math.min(Math.PI / 2 - minimum, Math.max(0, side - neutral));
                swing += (extra - swing) * a;
                double along = look.dot(nose);
                if (Math.hypot(along, look.y) > 1e-4) {
                    double target = Math.atan2(-look.y, along);
                    elevation += Math.IEEEremainder(target - elevation, 2 * Math.PI) * a;
                }
            }
        }
        // Return behind the tail before descending under the belly.
        double arc = 1 - smooth(belly / .30);
        double tilt = base + Math.IEEEremainder(elevation - base, 2 * Math.PI) * arc;
        double angle = sideSign * (minimum + swing * arc);
        double reach = radius * Math.cos(angle);
        double down = .5 * box.getYsize() + 2.2;
        double height = reach * Math.sin(tilt);
        height -= (height + down) * smooth((belly - .30) / .35);
        double aft = reach * Math.cos(tilt) * (1 - smooth((belly - .65) / .35));
        Vec3 local = center.add(nose.scale(-aft)).add(wing.scale(radius * Math.sin(angle))).add(0, height, 0);
        Vec3 lens = VsPhysics.pointToWorld(ship, local, true);
        if (lens == null || !Double.isFinite(lens.lengthSqr())) { reset(); return origin; }
        Vec3 at = origin.lerp(lens, mix);
        if (mix < 1 && belly > 0 && !mc.options.getCameraType().isFirstPerson()) {
            // Clear the tail on entry without bending a centreline view toward the right wing.
            double entryArc = Math.min(42, halfLength * 1.3 + 1) * Math.sin(Math.PI * mix) * belly;
            at = at.subtract(forward.scale(entryArc));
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
