package com.yourname.radaraddon.crew;

/**
 * User 11-19 ("炮弹没有命中黄色的圈"): where the round will go - the CBC big-cannon round's flight stepped tick by tick from
 * the muzzle with the barrel's current direction, the same physics as {@code FireControlSolver.simulate} (the per-tick drag
 * force against the velocity, linear or quadratic in speed and never more than the speed, plus gravity; position moved by
 * v + F/2, then v += F), until a hit test along each tick's segment says where it stops. The predicted impact marker in the
 * sight and in third person is that point. Pure (no Minecraft types). Top-level.
 */
public final class CrewTrajectory {
    private CrewTrajectory() {}

    /** Longest flight followed (ticks): 10 s. */
    public static final int MAX_TICKS = 200;

    /** Where a straight segment a -> b first hits something, as a fraction 0..1 of it; NaN = clear. */
    @FunctionalInterface
    public interface Hit {
        double at(double ax, double ay, double az, double bx, double by, double bz);
    }

    /** CBC's gravity sign (as FireControlSolver.solveCbc): a positive value pulls down, 0 is the default -0.05. */
    public static double gravity(double g) {
        if (g == 0 || !Double.isFinite(g)) return -0.05;
        return g > 0 ? -g : g;
    }

    /** One tick in place on {x, y, z, vx, vy, vz}. */
    public static void step(double[] s, double gravity, double drag, boolean quadratic) {
        double vx = s[3], vy = s[4], vz = s[5];
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        double fx = 0, fy = gravity, fz = 0;
        if (speed > 1e-6) {
            double d = drag;
            if (quadratic) d *= speed;
            d = Math.min(d, speed);
            fx = -vx / speed * d;
            fy = -vy / speed * d + gravity;
            fz = -vz / speed * d;
        }
        s[0] += vx + 0.5 * fx;
        s[1] += vy + 0.5 * fy;
        s[2] += vz + 0.5 * fz;
        s[3] = vx + fx;
        s[4] = vy + fy;
        s[5] = vz + fz;
    }

    /**
     * The impact point {x, y, z, ticks}: from {@code from} along the unit {@code dir} at {@code speed} b/t, stepped until
     * {@code hit} reports a hit on a tick's segment, the round falls below {@code floorY}, or {@link #MAX_TICKS} pass (then the
     * last point, ticks = -1). Null for a bad start.
     */
    public static double[] impact(double[] from, double[] dir, double speed, double gravity, double drag, boolean quadratic, double floorY, Hit hit) {
        if (from == null || dir == null || !(speed > 0) || !Double.isFinite(speed)) return null;
        double len = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        if (!(len > 1e-9)) return null;
        double g = gravity(gravity), dr = drag > 0 && Double.isFinite(drag) ? drag : 0;
        double[] s = {from[0], from[1], from[2], dir[0] / len * speed, dir[1] / len * speed, dir[2] / len * speed};
        for (int t = 1; t <= MAX_TICKS; t++) {
            double ax = s[0], ay = s[1], az = s[2];
            step(s, g, dr, quadratic);
            double f = hit == null ? Double.NaN : hit.at(ax, ay, az, s[0], s[1], s[2]);
            if (f >= 0 && f <= 1) return new double[]{ax + (s[0] - ax) * f, ay + (s[1] - ay) * f, az + (s[2] - az) * f, t};
            if (s[1] < floorY) {
                double k = (ay - floorY) / (ay - s[1]);
                return new double[]{ax + (s[0] - ax) * k, floorY, az + (s[2] - az) * k, t};
            }
        }
        return new double[]{s[0], s[1], s[2], -1};
    }
}
