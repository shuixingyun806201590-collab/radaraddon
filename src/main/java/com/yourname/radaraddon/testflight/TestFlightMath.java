package com.yourname.radaraddon.testflight;

/**
 * Unit-explicit control math for the opt-in VS test pilot. No game objects or mutable shared state.
 * Vectors are world-space metres/seconds; quaternions are body-to-world, ordered x,y,z,w.
 * The captured attitude is held: a seat's body-relative view must never become an attitude target.
 * All array results are newly allocated. Invalid input returns null, never an unsafe force.
 */
public final class TestFlightMath {
    public static final double GRAVITY = 10.0;
    public static final double VELOCITY_GAIN = 5.0;
    /** Norm of the feedback acceleration, before the separate gravity feed-forward. */
    public static final double MAX_ACCELERATION = 30.0;
    public static final double HOVER_POSITION_GAIN = 1.5;
    public static final double MAX_HOVER_SPEED = 15.0;
    public static final double ATTITUDE_GAIN = 8.0;
    public static final double SPIN_DAMPING = 5.0;
    public static final double MAX_ANGULAR_ACCELERATION = 3.0;

    private TestFlightMath() {}

    public static boolean finite(double... values) {
        if (values == null) return false;
        for (double value : values) if (!Double.isFinite(value)) return false;
        return true;
    }

    /** Overflow/underflow-safe Euclidean norm (infinity is possible for a truly oversized norm). */
    public static double norm(double x, double y, double z) {
        return Math.hypot(Math.hypot(x, y), z);
    }

    /** Direction is normalized exactly once; speed is in m/s, with no tick-rate multiplier. */
    public static double[] targetVelocity(double dx, double dy, double dz, double speed) {
        if (!finite(dx, dy, dz, speed) || speed < 0.0) return null;
        if (speed == 0.0) return new double[3];
        double scale = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (scale == 0.0) return null;
        dx /= scale;
        dy /= scale;
        dz /= scale;
        double length = norm(dx, dy, dz);
        double[] result = {dx / length * speed, dy / length * speed, dz / length * speed};
        return finite(result) ? result : null;
    }

    /** Velocity servo, m/s². Multiply by the real mass once when submitting a physical force. */
    public static double[] acceleration(double tx, double ty, double tz, double vx, double vy, double vz) {
        if (!finite(tx, ty, tz, vx, vy, vz)) return null;
        double[] a = capped(VELOCITY_GAIN * (tx - vx), VELOCITY_GAIN * (ty - vy),
                VELOCITY_GAIN * (tz - vz), MAX_ACCELERATION);
        if (a == null) return null;
        a[1] += GRAVITY;
        return a;
    }

    /** Position hold requests a bounded velocity; both current and hold positions are world coordinates. */
    public static double[] hoverVelocity(double px, double py, double pz, double hx, double hy, double hz) {
        if (!finite(px, py, pz, hx, hy, hz)) return null;
        return capped(HOVER_POSITION_GAIN * (hx - px), HOVER_POSITION_GAIN * (hy - py),
                HOVER_POSITION_GAIN * (hz - pz), MAX_HOVER_SPEED);
    }

    /** Normalize without squaring possibly huge/subnormal components; a zero quaternion is invalid. */
    public static double[] normalizeQuaternion(double[] q) {
        if (q == null || q.length != 4 || !finite(q)) return null;
        double scale = Math.max(Math.max(Math.abs(q[0]), Math.abs(q[1])),
                Math.max(Math.abs(q[2]), Math.abs(q[3])));
        if (scale == 0.0) return null;
        double x = q[0] / scale, y = q[1] / scale, z = q[2] / scale, w = q[3] / scale;
        double length = Math.hypot(Math.hypot(x, y), Math.hypot(z, w));
        return new double[]{x / length, y / length, z / length, w / length};
    }

    /**
     * Shortest world-space attitude error with angular damping (rad/s²).
     * q and -q are equivalent, including the exactly antipodal 180-degree case.
     */
    public static double[] angularAcceleration(double[] targetQuat, double[] currentQuat,
                                                double wx, double wy, double wz) {
        if (!finite(wx, wy, wz)) return null;
        double[] t = normalizeQuaternion(targetQuat), c = normalizeQuaternion(currentQuat);
        if (t == null || c == null) return null;
        // target * conjugate(current): error is in world axes, matching VS angular velocity.
        double x = -t[3] * c[0] + t[0] * c[3] - t[1] * c[2] + t[2] * c[1];
        double y = -t[3] * c[1] + t[0] * c[2] + t[1] * c[3] - t[2] * c[0];
        double z = -t[3] * c[2] - t[0] * c[1] + t[1] * c[0] + t[2] * c[3];
        double w = t[3] * c[3] + t[0] * c[0] + t[1] * c[1] + t[2] * c[2];
        // Canonical axis when w == +/-0 makes the two encodings of an exact half-turn identical.
        if (w < 0.0 || (w == 0.0 && negativeAxis(x, y, z))) {
            x = -x; y = -y; z = -z; w = -w;
        }
        double sine = norm(x, y, z);
        double factor = sine < 1.0e-12 ? 2.0 : 2.0 * Math.atan2(sine, Math.max(0.0, w)) / sine;
        return capped(ATTITUDE_GAIN * factor * x - SPIN_DAMPING * wx,
                ATTITUDE_GAIN * factor * y - SPIN_DAMPING * wy,
                ATTITUDE_GAIN * factor * z - SPIN_DAMPING * wz, MAX_ANGULAR_ACCELERATION);
    }

    /**
     * Full BODY inertia tensor (row-major 3x3, kg·m²) times bounded WORLD angular acceleration.
     * A scalar largest diagonal over-torques a long thin hull's low-inertia axes; never substitute one.
     * This returns I_world * alpha_world; it does not inject extra gyroscopic compensation.
     */
    public static double[] torque(double[] currentQuat, double[] bodyInertiaRowMajor9, double[] alphaWorld) {
        double[] q = normalizeQuaternion(currentQuat);
        if (q == null || alphaWorld == null || alphaWorld.length != 3 || !finite(alphaWorld)
                || !positiveInertia(bodyInertiaRowMajor9)) return null;
        double[] body = rotate(q[0], q[1], q[2], q[3], alphaWorld[0], alphaWorld[1], alphaWorld[2], true);
        double[] i = bodyInertiaRowMajor9;
        double tx = i[0] * body[0] + i[1] * body[1] + i[2] * body[2];
        double ty = i[3] * body[0] + i[4] * body[1] + i[5] * body[2];
        double tz = i[6] * body[0] + i[7] * body[1] + i[8] * body[2];
        if (!finite(tx, ty, tz)) return null;
        double[] world = rotate(q[0], q[1], q[2], q[3], tx, ty, tz, false);
        return finite(world) ? world : null;
    }

    private static boolean positiveInertia(double[] i) {
        if (i == null || i.length != 9 || !finite(i)) return false;
        double scale = Math.max(i[0], Math.max(i[4], i[8]));
        if (!(scale > 0.0) || i[0] <= 0.0 || i[4] <= 0.0 || i[8] <= 0.0) return false;
        // Scaling avoids determinant overflow. Symmetry is necessary for a physical inertia tensor.
        double a = i[0] / scale, b = i[1] / scale, c = i[2] / scale;
        double d = i[4] / scale, e = i[5] / scale, f = i[8] / scale;
        if (Math.abs(b - i[3] / scale) > 1.0e-9 || Math.abs(c - i[6] / scale) > 1.0e-9
                || Math.abs(e - i[7] / scale) > 1.0e-9) return false;
        // Cholesky positive-definite check, retaining very anisotropic but nonsingular hulls.
        double l00 = Math.sqrt(a), l10 = b / l00, l20 = c / l00;
        double r11 = d - l10 * l10;
        if (!(r11 > 0.0)) return false;
        double l11 = Math.sqrt(r11), l21 = (e - l20 * l10) / l11;
        return f - l20 * l20 - l21 * l21 > 0.0;
    }

    private static boolean negativeAxis(double x, double y, double z) {
        if (x != 0.0) return x < 0.0;
        if (y != 0.0) return y < 0.0;
        return z < 0.0;
    }

    private static double[] capped(double x, double y, double z, double cap) {
        if (!finite(x, y, z)) return null;
        double max = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
        if (max == 0.0) return new double[3];
        double scaledLength = norm(x / max, y / max, z / max);
        if (max > cap / scaledLength) {
            return new double[]{(x / max) / scaledLength * cap, (y / max) / scaledLength * cap,
                    (z / max) / scaledLength * cap};
        }
        return new double[]{x, y, z};
    }

    private static double[] rotate(double x, double y, double z, double w,
                                   double vx, double vy, double vz, boolean inverse) {
        if (inverse) { x = -x; y = -y; z = -z; }
        return new double[]{
                (1.0 - 2.0 * (y * y + z * z)) * vx + 2.0 * (x * y - z * w) * vy + 2.0 * (x * z + y * w) * vz,
                2.0 * (x * y + z * w) * vx + (1.0 - 2.0 * (x * x + z * z)) * vy + 2.0 * (y * z - x * w) * vz,
                2.0 * (x * z - y * w) * vx + 2.0 * (y * z + x * w) * vy + (1.0 - 2.0 * (x * x + y * y)) * vz};
    }
}
