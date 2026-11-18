package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM-P (card 3.2-5): a peek's straight slide - the step this tick toward a point at a speed in blocks per tick, never
 * past it (the last step is what is left), and whether a straight run stays on one floor over standable cells (else the goal
 * falls back to its path). Pure Java, top-level.
 */
public final class SoldierSlide {
    /** Arrived within this (blocks); the longest straight run. */
    public static final double ARRIVE = 0.05, MAX_RUN = 4.5;
    /** Peek / return speeds, blocks per tick (1 block: 4 / 3 ticks). */
    public static final double PEEK_SPEED = 0.25, RETURN_SPEED = 0.34;

    private SoldierSlide() {}

    /** {dx, dz, arrived (1 / 0)}: this tick's move from (px, pz) toward (tx, tz). */
    public static double[] step(double px, double pz, double tx, double tz, double speed) {
        double dx = tx - px, dz = tz - pz, d = Math.hypot(dx, dz);
        if (d <= ARRIVE) return new double[]{0, 0, 1};
        double s = Math.min(speed, d);
        return new double[]{dx / d * s, dz / d * s, d - s <= ARRIVE ? 1 : 0};
    }

    /** A straight run from (x0, z0) to (x1, z1) on floor y: at most MAX_RUN, every cell it crosses (quarter-block steps) standable at y. */
    public static boolean passable(SoldierGround g, int y, double x0, double z0, double x1, double z1) {
        double d = Math.hypot(x1 - x0, z1 - z0);
        if (d > MAX_RUN) return false;
        int n = Math.max(1, (int) Math.ceil(d / 0.25));
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            int cx = (int) Math.floor(x0 + (x1 - x0) * t), cz = (int) Math.floor(z0 + (z1 - z0) * t);
            if (!g.loaded(cx, cz) || !g.standable(cx, y, cz)) return false;
        }
        return true;
    }
}
