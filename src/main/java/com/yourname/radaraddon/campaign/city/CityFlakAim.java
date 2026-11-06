package com.yourname.radaraddon.campaign.city;

/**
 * PL-016 S4b fixes (user 11-06 after testing the town flak): the pure part of a town gun's shot.
 * <ul>
 * <li>Elevation gate: a gun shoots only at 35..90 degrees ("低于 35° 一律不开火", or the rounds land on the players' tanks and cars
 * and on the houses around the pit): both the target and the barrel's aim must be at least {@link #ELEV_MIN} up.</li>
 * <li>Ballistics as CBC flies its shells (AbstractCannonProjectile: each tick the round moves by its velocity, then the velocity
 * loses drag x speed and gains gravity; linear drag): {@link #solve} finds where to point the barrel so the round meets a target
 * moving in a straight line, and the tick it meets it - the heavy guns' timed fuze is set to that tick ("把大炮的引信改成定时引信").</li>
 * <li>The fuze: CBC's timed fuze ({@code FuzeTimer}, ticks) counts down once a tick in flight and bursts at 0: {@link #fuze}.</li>
 * <li>The shell is made {@link #OUT} blocks out along the barrel's aim (not inside the muzzle block, where a low shot met the pit's
 * walls at once), and the path is checked for blocks up to {@link #CLEAR} short of the burst ({@link #path}).</li>
 * </ul>
 * Pure: no game class (tested offline by tools/ai/test_city_flak_aim.py).
 */
public final class CityFlakAim {
    private CityFlakAim() {}

    /** Lowest elevation a town gun shoots at (degrees; user 11-06: 35..90). */
    public static final double ELEV_MIN = 35;
    /** The timed fuze: at least this many ticks (the shell is clear of the town's roofs), at most CBC's dial (495). */
    public static final int FUZE_MIN = 3, FUZE_MAX = 495;
    /** The shell is made this far out along the aim; the path is checked up to this far short of the burst (the target's hull). */
    public static final double OUT = 2.0, CLEAR = 16.0;
    /** A solved shot must pass this close to the target (blocks), or there is none. */
    public static final double MISS = 2.0;

    /** Elevation of the vector (dx, dy, dz) in degrees (90 straight up; a zero vector is 0). */
    public static double elevation(double dx, double dy, double dz) {
        double h = Math.sqrt(dx * dx + dz * dz);
        if (h < 1.0e-9 && Math.abs(dy) < 1.0e-9) return 0;
        return Math.toDegrees(Math.atan2(dy, h));
    }

    /** The gun may shoot along (dx, dy, dz): at least {@link #ELEV_MIN} up. */
    public static boolean elevOk(double dx, double dy, double dz) {
        return elevation(dx, dy, dz) >= ELEV_MIN;
    }

    /**
     * Where the round is after t ticks (t may be fractional: linear between ticks): from the origin, launched with velocity (vx, vy,
     * vz) blocks/tick, gravity g (positive: down) and drag c per tick. out[0..2].
     */
    public static void at(double vx, double vy, double vz, double g, double c, double t, double[] out) {
        double x = 0, y = 0, z = 0, keep = Math.max(0, 1 - c);   // drag force c x speed against the motion: speed x (1 - c)
        int n = (int) Math.floor(t);
        for (int k = 0; k < n; k++) {
            x += vx; y += vy; z += vz;
            vx *= keep; vy *= keep; vz *= keep;
            vy -= g;
        }
        double f = t - n;
        out[0] = x + vx * f;
        out[1] = y + vy * f;
        out[2] = z + vz * f;
    }

    /** Ticks for a round at speed v (drag c) to go d blocks in a straight line, ignoring gravity; NaN when it never gets there. */
    public static double straightTime(double d, double v, double c) {
        if (d <= 0) return 0;
        if (c <= 0) return d / v;
        double q = 1 - d * c / v;
        if (q <= 0) return Double.NaN;
        return Math.log(q) / Math.log(1 - c);
    }

    /**
     * The shot at a target at p (relative to the muzzle) moving v blocks/tick, for a round of speed s, gravity g, drag c: {aim x, y,
     * z (relative to the muzzle; the barrel points there), t (ticks to the meeting)}, or null when the round cannot reach it within
     * maxT ticks. Six passes of: when does a round shot this way get as far out as the target is then ({@link #meet}), and by how
     * much does it pass beside it there - the aim moves by that (lead, drop and the slowing climb solved together).
     */
    public static double[] solve(double px, double py, double pz, double vx, double vy, double vz, double s, double g, double c, double maxT) {
        double t0 = straightTime(Math.sqrt(px * px + py * py + pz * pz), s, c);
        if (Double.isNaN(t0) || t0 > maxT) return null;
        double ax = px + vx * t0, ay = py + vy * t0, az = pz + vz * t0, t = t0;
        double[] r = new double[3];
        boolean reached = false;
        for (int pass = 0; pass < 8; pass++) {
            double al = Math.sqrt(ax * ax + ay * ay + az * az);
            if (al < 1.0e-9) return null;
            double ux = ax / al, uy = ay / al, uz = az / al;
            t = meet(ux * s, uy * s, uz * s, g, c, px, py, pz, vx, vy, vz, maxT);
            reached = t >= 0;
            t = Math.abs(t);   // not reached: the time it came nearest, to aim off from all the same
            at(ux * s, uy * s, uz * s, g, c, t, r);
            ax += px + vx * t - r[0]; ay += py + vy * t - r[1]; az += pz + vz * t - r[2];   // aim off by where it passed beside it
        }
        if (!reached) return null;
        double al = Math.sqrt(ax * ax + ay * ay + az * az);   // the last aim: does it really meet the target?
        at(ax / al * s, ay / al * s, az / al * s, g, c, t, r);
        double mx = px + vx * t - r[0], my = py + vy * t - r[1], mz = pz + vz * t - r[2];
        return mx * mx + my * my + mz * mz <= MISS * MISS ? new double[]{ax, ay, az, t} : null;
    }

    /**
     * The first time (ticks, fractional) a round launched with (wx, wy, wz) is as far from the muzzle as the target (p + v t) is then;
     * when it never gets that far within maxT, minus the tick it came nearest.
     */
    static double meet(double wx, double wy, double wz, double g, double c, double px, double py, double pz, double vx, double vy,
                       double vz, double maxT) {
        double x = 0, y = 0, z = 0, keep = Math.max(0, 1 - c);
        double prev = -Math.sqrt(px * px + py * py + pz * pz), best = prev;
        int bestK = 1;
        for (int k = 1; k <= Math.ceil(maxT); k++) {
            x += wx; y += wy; z += wz;
            wx *= keep; wy *= keep; wz *= keep;
            wy -= g;
            double tx = px + vx * k, ty = py + vy * k, tz = pz + vz * k;
            double f = Math.sqrt(x * x + y * y + z * z) - Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (f >= 0) {
                double t = k - 1 + (-prev) / (f - prev);   // between the ticks, linearly
                return t <= maxT ? Math.max(t, 1.0e-6) : -Math.min(k, maxT);
            }
            if (f > best) { best = f; bestK = k; }
            prev = f;
        }
        return -bestK;
    }

    /** CBC's timed fuze for a meeting t ticks out: the nearest whole tick, kept within {@link #FUZE_MIN}..{@link #FUZE_MAX}. */
    public static int fuze(double t) {
        long n = Math.round(t);
        return (int) Math.max(FUZE_MIN, Math.min(FUZE_MAX, n));
    }

    /**
     * Points along the round's path to test for blocks: from {@link #OUT} out of the muzzle, one a tick, until {@link #CLEAR} short of
     * the meeting point (the target itself is no obstacle); relative to the muzzle, {x, y, z} each. Includes the first point.
     */
    public static double[][] path(double ax, double ay, double az, double s, double g, double c, double t) {
        double al = Math.sqrt(ax * ax + ay * ay + az * az);
        if (al < 1.0e-9) return new double[0][];
        double ux = ax / al, uy = ay / al, uz = az / al;
        double[] end = new double[3];
        at(ux * s, uy * s, uz * s, g, c, t, end);
        double total = Math.sqrt(end[0] * end[0] + end[1] * end[1] + end[2] * end[2]);
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        pts.add(new double[]{ux * OUT, uy * OUT, uz * OUT});
        double[] r = new double[3];
        for (int k = 1; k <= (int) Math.ceil(t); k++) {
            at(ux * s, uy * s, uz * s, g, c, Math.min(k, t), r);
            double gone = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
            if (gone <= OUT) continue;
            if (gone > total - CLEAR) break;
            pts.add(new double[]{r[0], r[1], r[2]});
        }
        return pts.toArray(new double[0][]);
    }
}
