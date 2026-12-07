package com.yourname.radaraddon.ai.acm.maneuver;

/** Fighter tuning in metres/second and seconds. Not a helicopter or bomber multiplier. */
public final class FighterCombatEnvelope {
    public static final double FLOOR = 80.0;
    public static final double STALL = 110.0;
    public static final double CORNER = 260.0;
    public static final double CRUISE = 260.0;
    public static final double FAST = 360.0;
    public static final double MAX = 440.0;
    public static final double TURN = 220.0;
    public static final double MAX_G = 9.0;
    public static final double GRAVITY = 9.8;
    public static final double ACCELERATION = 35.0;
    private FighterCombatEnvelope() {}

    /** Corner turn rate in degrees/tick, matching ACM energy units. */
    public static double cornerTurnDegPerTick() {
        return Math.toDegrees(Math.sqrt(MAX_G * MAX_G - 1.0) * GRAVITY / CORNER) / 20.0;
    }

    /** Planning limit, rad/s, matching the default energy model's lift/g curve. */
    public static double turnRateRadians(double speed) {
        double peak = cornerTurnDegPerTick();
        double deg = speed > CORNER ? peak * CORNER / speed
                : 0.15 + (peak - 0.15) * Math.max(0.0, (speed - STALL) / (CORNER - STALL));
        return Math.toRadians(deg) * 20.0;
    }

    /** TAC is an explicit fighter controller; old blueprint cruise values select its new default. */
    public static double tacticalCruise(double nativeCruise) {
        return Double.isFinite(nativeCruise) && nativeCruise > 120.0 ? Math.min(MAX, nativeCruise) : CRUISE;
    }

    /** Add closure only within the fighter's own envelope; a 1000 m/s target can escape. */
    public static double interceptSpeed(double trackedSpeedMps) {
        if (!Double.isFinite(trackedSpeedMps) || trackedSpeedMps < 0) return FAST;
        return Math.min(MAX, Math.max(FAST, trackedSpeedMps + 60.0));
    }

    /** Retune the legacy fighter's automatic maneuver bands; explicit scripted speeds bypass this. */
    public static double legacyManeuverSpeed(double speed) {
        if (!Double.isFinite(speed)) return CRUISE;
        if (speed <= 12.0) return Math.max(0.0, speed);
        if (speed > 120.0) return Math.min(MAX, speed); // already configured in the high-speed envelope
        if (speed <= 48.0) return Math.max(STALL, TURN + (speed - 44.0) * 10.0);
        if (speed <= 52.0) return CRUISE + (speed - 48.0) * 25.0;
        if (speed <= 58.0) return FAST + (speed - 52.0) * (MAX - FAST) / 6.0;
        // Automatic energy/gun schedules may go above their former nominal speed.
        return MAX;
    }

    /** Constant-speed intercept against the perceived track. All velocities are m/s. */
    public static double interceptLeadSeconds(double dx, double dy, double dz,
                                              double vx, double vy, double vz, double ownSpeed) {
        double c = dx * dx + dy * dy + dz * dz;
        double a = vx * vx + vy * vy + vz * vz - ownSpeed * ownSpeed;
        double b = 2.0 * (dx * vx + dy * vy + dz * vz);
        double t = Double.NaN;
        if (Math.abs(a) < 1.0e-8) {
            if (Math.abs(b) > 1.0e-8) t = -c / b;
        } else {
            double disc = b * b - 4.0 * a * c;
            if (disc >= 0.0) {
                // Stable quadratic roots, including nearly equal target/own speeds.
                double q = -0.5 * (b + Math.copySign(Math.sqrt(disc), b));
                double t1 = q / a, t2 = q != 0.0 ? c / q : Double.NaN;
                if (t1 > 0.0) t = t1;
                if (t2 > 0.0 && (!(t > 0.0) || t2 < t)) t = t2;
            }
        }
        // An escaping target does not give us extra speed or a fictitious intercept.
        if (!(t > 0.0) || !Double.isFinite(t)) return 0.0;
        return Math.min(20.0, t);
    }
}
