package com.yourname.radaraddon.firecontrol.norden;

/**
 * Release timing (NB-1). A bomb can only leave on a server tick, so each tick the sight compares the impact of a release now (I0)
 * with the impact of a release one tick later (I1, from the aircraft state stepped by its measured displacement). The impact point
 * walks along the track by |I1 - I0| a tick; the target sits {@code along} blocks ahead of I0 on that line. Releasing on the tick
 * where the target is nearest the impact point leaves at most half a tick of ground travel as the range error.
 * Pure maths; top-level class.
 */
public final class NordenReleaseClock {
    public static final int WAIT = 0, RELEASE = 1, LATE = 2, NO_SOLUTION = 3;
    /** A release this many ticks after the best tick is still taken (one tick of jitter); later is LATE. */
    public static final double LATE_TICKS = 1.0;

    private NordenReleaseClock() {}

    /**
     * Result layout (written into out[5]): [0] decision, [1] ticks to the release tick (fractional; negative when past), [2] range
     * error along the track if released now (blocks, + = falls short of the target), [3] cross-track error (blocks, + = target right of
     * the track), [4] impact-point travel per tick (blocks).
     *
     * @param lead release this many ticks before the target tick (stick release: half the train ahead of the aim point), 0 for one bomb
     */
    public static void decide(double tx, double tz, NordenImpact now, NordenImpact next, double lead, double[] out) {
        if (now == null || next == null) { fill(out, NO_SOLUTION, 0, 0, 0, 0); return; }
        double ax = next.x - now.x, az = next.z - now.z, step = Math.hypot(ax, az);
        if (step < 1e-6) {
            // Hovering: no along-track motion; release only if the target is under the impact point already.
            double ex = tx - now.x, ez = tz - now.z;
            fill(out, Math.hypot(ex, ez) < 0.5 ? RELEASE : NO_SOLUTION, 0, Math.hypot(ex, ez), 0, 0);
            return;
        }
        ax /= step; az /= step;
        double ex = tx - now.x, ez = tz - now.z;
        double along = ex * ax + ez * az;
        // Right of the track (+x east, +z south): heading north (0,-1) has east (1,0) on its right, i.e. right = (-az, ax).
        double cross = ex * -az + ez * ax;
        double ttg = along / step - lead;
        int d;
        if (ttg <= 0.5 && ttg > -0.5 - LATE_TICKS) d = RELEASE;
        else if (ttg <= -0.5 - LATE_TICKS) d = LATE;
        else d = WAIT;
        fill(out, d, ttg, along, cross, step);
    }

    private static void fill(double[] out, double d, double ttg, double along, double cross, double step) {
        out[0] = d; out[1] = ttg; out[2] = along; out[3] = cross; out[4] = step;
    }
}
