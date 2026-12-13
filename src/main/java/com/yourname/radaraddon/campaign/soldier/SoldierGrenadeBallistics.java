package com.yourname.radaraddon.campaign.soldier;

/**
 * The hand grenade's free-flight trajectory, in blocks and server ticks. The float constants deliberately match
 * ThrowableProjectile.tick: move first, multiply by 0.99F, then subtract getGravity(). No continuous-gravity approximation.
 * Pure Java so the planner and its independent checks use the same units as the actual projectile.
 */
public final class SoldierGrenadeBallistics {
    public static final double DRAG = (double) 0.99F;
    public static final double WATER_DRAG = (double) 0.8F;
    public static final double GRAVITY = (double) 0.05F;
    public static final double LOW_PITCH = 35.0, HIGH_PITCH = 55.0, SPEED_MAX = 1.45;
    public static final int FUSE = 60, MAX_FLIGHT = 50;
    public static final float POWER = 2.5F;
    private static final double LAND_TOLERANCE = 0.02;

    private SoldierGrenadeBallistics() {}

    /**
     * Initial horizontal speed, initial vertical speed, and fractional arrival tick; null if no descending crossing can
     * reach (horizontal, dy) before MAX_FLIGHT at the requested pitch. A high arc is tried only when the lower one is blocked.
     */
    public static double[] lob(double horizontal, double dy, boolean high) {
        if (!Double.isFinite(horizontal) || !Double.isFinite(dy) || horizontal <= 0 || horizontal > 64 || Math.abs(dy) > 64)
            return null;
        double pitch = Math.toRadians(high ? HIGH_PITCH : LOW_PITCH);
        double cosine = Math.cos(pitch), sine = Math.sin(pitch);
        double previous = 0;
        for (int i = 1; i <= 145; i++) {
            double speed = Math.min(SPEED_MAX, i * 0.01);
            double[] landing = land(speed * cosine, speed * sine, dy);
            if (landing != null && landing[0] >= horizontal) {
                double low = previous, upper = speed;
                for (int j = 0; j < 36; j++) {
                    double middle = (low + upper) * 0.5;
                    double[] at = land(middle * cosine, middle * sine, dy);
                    if (at == null || at[0] < horizontal) low = middle; else upper = middle;
                }
                double vx = upper * cosine, vy = upper * sine;
                double[] at = land(vx, vy, dy);
                if (at == null || Math.abs(at[0] - horizontal) > LAND_TOLERANCE || at[1] > MAX_FLIGHT) return null;
                return new double[]{vx, vy, at[1]};
            }
            previous = speed;
        }
        return null;
    }

    /** Descending height crossing: {horizontal distance, fractional tick}, or null. No world queries. */
    public static double[] land(double horizontalVelocity, double verticalVelocity, double dy) {
        if (!Double.isFinite(horizontalVelocity) || !Double.isFinite(verticalVelocity) || !Double.isFinite(dy)
                || horizontalVelocity <= 0 || Math.hypot(horizontalVelocity, verticalVelocity) > SPEED_MAX + 1.0e-8)
            return null;
        double x = 0, y = 0, vx = horizontalVelocity, vy = verticalVelocity;
        for (int tick = 1; tick <= MAX_FLIGHT; tick++) {
            double beforeX = x, beforeY = y;
            x += vx;
            y += vy;
            vx *= DRAG;
            vy = vy * DRAG - GRAVITY;
            if (beforeY > dy && y <= dy) {
                double fraction = (beforeY - dy) / (beforeY - y);
                return new double[]{beforeX + fraction * (x - beforeX), tick - 1 + fraction};
            }
            if (y < dy && y < beforeY) return null;
        }
        return null;
    }
}
