package com.yourname.radaraddon.limb.core;

/** Immutable guidance passed from the server to the existing VS foot controller. All heights are COM heights. */
public record S50Flight(double start, double apex, double x, double y, double z, double arrival, boolean glide) {
    public static final double GRAVITY = .33, APPROACH = 6, TIMEOUT = 21;
    private static final double G = CoreHull.G, ACCEL = 1.8 * G;

    public static double height(double distance) {
        return Math.max(16, Math.min(80, 16 + .65 * distance));
    }

    public static S50Flight start(double now, double originY, double distance, double x, double y, double z) {
        return start(now,originY,originY,distance,x,y,z);
    }

    /** Measure height from the higher standing surface. The launch may start with the legs compressed. */
    public static S50Flight start(double now,double originY,double standY,double distance,double x,double y,double z) {
        double peak = Math.max(Math.max(originY, standY), y) + height(distance);
        // Accelerate, coast, then descend with the glider. Begin horizontal braking before the pads unfold.
        double rise = Math.sqrt(2 * (peak-originY) * (1/ACCEL + 1/G));
        double fall = Math.sqrt(2 * (peak-y) / (GRAVITY*G));
        return new S50Flight(now, peak, x, y, z, now + rise + fall - .3, false);
    }

    public S50Flight descend(double x, double y, double z) {
        return new S50Flight(start, apex, x, y, z, arrival, true);
    }

    public boolean valid(double now) {
        return Double.isFinite(now + start + apex + x + y + z + arrival) && now >= start && now-start < TIMEOUT;
    }

    /** Physics substep. Bound both the hydraulic thrust and the lateral steering, even after a late plan. */
    void apply(double now, CoreState s, CoreHull h) {
        if (!valid(now) || !(s.mass > 0) || !Double.isFinite(s.mass)) return;
        double dy = apex - s.p[1], ay;
        if (!glide && dy > .2 && now-start < 3 && (now-start<.22 || s.v[1] > -.6)) {
            // Energy still needed to coast to the apex. No single-tick velocity change.
            double speed = Math.sqrt(2 * G * dy);
            ay = -G + Math.min(G + ACCEL, Math.max(0, (speed - s.v[1]) * 28));
        } else if (!glide && s.v[1] > 0) {
            ay = -G;
        } else {
            // 0.33g in the glide, flare into a 3 block/s touchdown. Do not hold altitude over a missing pad.
            double gap = Math.max(0, s.p[1]-y);
            double limit = Math.min(16, Math.sqrt(9 + 19 * gap));
            ay = Math.max(-GRAVITY * G, Math.min(1.8 * G, (-limit - s.v[1]) * 7));
        }
        double dx = x - s.p[0], dz = z - s.p[2], duration = Math.max(.55, arrival - now);
        double distance = Math.max(.01, Math.hypot(dx,dz));
        double inverse = Math.min(1 / duration, Math.min(17, Math.sqrt(10*distance)) / distance);
        double ax = (dx * inverse - s.v[0]) * 3.5, az = (dz * inverse - s.v[2]) * 3.5;
        double cap = Math.min(1, 7 / Math.max(.01, Math.hypot(ax,az)));
        h.launchForce = s.mass * (G + ay);
        h.glideX = s.mass * ax * cap;
        h.glideZ = s.mass * az * cap;
    }
}
