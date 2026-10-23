package com.yourname.radaraddon.munition;

/**
 * Point-mass bomb flight per server tick, replacing the vanilla arrow's 0.99 velocity factor and 0.05 blocks/tick^2
 * gravity (twice real gravity, and a drag proportional to speed: every bomb topped out near 100 m/s and a toss release
 * flew no further than a level one). Quadratic drag by class ({@link BombDrag}), 9.81 m/s^2 gravity, air thinning with
 * altitude the way the flight kernel does it. Guided bombs steer only as far as their fins can turn the velocity: no
 * energy is added. Units: blocks, ticks. Pure maths; top-level class.
 */
public final class BombBallistics {
    /** 9.81 m/s^2 in blocks/tick^2. */
    public static final double G = 9.81 / 400.0;
    /** Lift the tail kit can pull per unit of drag (L/D of a finned body at its maximum useful angle), and a 4 g cap. */
    public static final double LIFT_PER_DRAG = 8.0, MAX_LATERAL = 4 * G;
    /** Air density ratio: sea level at y 63, scale height 2300 blocks, floor 5 % (as the flight kernel). */
    public static double density(double y) {
        return Math.max(.05, Math.exp(-Math.max(0, y - 63) / 2300));
    }

    private BombBallistics() {}

    /** One tick of free flight: v (blocks/tick) is updated in place. */
    public static void step(double[] v, double y, double k0) {
        double s = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (s > 1e-9) {
            double dv = Math.min(s, k0 * density(y) * s * s);
            v[0] -= v[0] / s * dv;
            v[1] -= v[1] / s * dv;
            v[2] -= v[2] / s * dv;
        }
        v[1] -= G;
    }

    /** Largest turn of the velocity per tick (radians) the fins allow at this speed and height. */
    public static double maxTurn(double speed, double y, double k0) {
        if (speed < 1e-6) return 0;
        double lateral = Math.min(MAX_LATERAL, LIFT_PER_DRAG * k0 * density(y) * speed * speed);
        return lateral / speed;
    }

    /**
     * Guidance asked for velocity want; the bomb is flying cur. Returns cur turned toward want's direction by at most
     * maxTurn, at cur's speed (written into out).
     */
    public static void steer(double[] cur, double[] want, double y, double k0, double[] out) {
        double s = Math.sqrt(cur[0] * cur[0] + cur[1] * cur[1] + cur[2] * cur[2]);
        double w = Math.sqrt(want[0] * want[0] + want[1] * want[1] + want[2] * want[2]);
        if (s < 1e-6 || w < 1e-9) { out[0] = cur[0]; out[1] = cur[1]; out[2] = cur[2]; return; }
        double ax = cur[0] / s, ay = cur[1] / s, az = cur[2] / s, bx = want[0] / w, by = want[1] / w, bz = want[2] / w;
        double dot = Math.max(-1, Math.min(1, ax * bx + ay * by + az * bz));
        double angle = Math.acos(dot), max = maxTurn(s, y, k0);
        if (angle <= max || angle < 1e-9) { out[0] = bx * s; out[1] = by * s; out[2] = bz * s; return; }
        // rotate a toward b by max within their plane
        double px = bx - ax * dot, py = by - ay * dot, pz = bz - az * dot, pn = Math.sqrt(px * px + py * py + pz * pz);
        if (pn < 1e-9) { out[0] = cur[0]; out[1] = cur[1]; out[2] = cur[2]; return; }
        double c = Math.cos(max), sn = Math.sin(max);
        out[0] = (ax * c + px / pn * sn) * s;
        out[1] = (ay * c + py / pn * sn) * s;
        out[2] = (az * c + pz / pn * sn) * s;
    }

    /**
     * Where a bomb released at (x, y, z) with velocity v lands on height ty: {x, z, ticks}, or null if it does not
     * within maxTicks. Same integration as the server (move by v, then step).
     */
    public static double[] impact(double x, double y, double z, double vx, double vy, double vz, double ty, double k0, int maxTicks) {
        double[] v = {vx, vy, vz};
        for (int t = 0; t < maxTicks; t++) {
            double ny = y + v[1];
            if (ny <= ty) {
                double f = Math.abs(v[1]) > 1e-9 ? Math.max(0, Math.min(1, (ty - y) / v[1])) : 0;
                return new double[]{x + v[0] * f, z + v[2] * f, t + f};
            }
            x += v[0]; y = ny; z += v[2];
            step(v, y, k0);
        }
        return null;
    }
}
