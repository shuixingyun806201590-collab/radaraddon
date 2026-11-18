package com.yourname.radaraddon.campaign.soldier;

import java.util.function.Supplier;

/**
 * SOLDIER-FIX1 (TK-004): where a player really is, for the soldiers. A player seated on a VS hull sits in the shipyard (about
 * 2.87e7 out); the raw position is used only when it is inside the world, else the converted one (CampaignIntel.playerPos,
 * passed in lazily) - and that must be inside the world too, else the player is skipped (null). Distances and counts over the
 * resulting points. Pure Java, top-level.
 */
public final class SoldierWhere {
    /** Same limit as CrewRules.WORLD_LIMIT / CampaignIntel's inWorld (a test pins it). */
    public static final double WORLD_LIMIT = 2.7e7;

    private SoldierWhere() {}

    public static boolean inWorld(double x, double z) {
        return Double.isFinite(x) && Double.isFinite(z) && Math.abs(x) < WORLD_LIMIT && Math.abs(z) < WORLD_LIMIT;
    }

    public static boolean inWorld(double[] p) {
        return p != null && p.length >= 3 && Double.isFinite(p[1]) && inWorld(p[0], p[2]);
    }

    /** {x, y, z} in the world, or null: the raw point when it is in the world (convert not called), else convert's if in the world. */
    public static double[] pick(double rx, double ry, double rz, Supplier<double[]> convert) {
        if (Double.isFinite(ry) && inWorld(rx, rz)) return new double[]{rx, ry, rz};
        double[] c = convert == null ? null : convert.get();
        return inWorld(c) ? new double[]{c[0], c[1], c[2]} : null;
    }

    /** Nearest horizontal distance from (x, z) to the points; Double.MAX_VALUE when there are none. */
    public static double nearest(double[][] pts, double x, double z) {
        double best = Double.MAX_VALUE;
        if (pts != null) for (double[] p : pts) if (p != null) best = Math.min(best, Math.hypot(p[0] - x, p[2] - z));
        return best;
    }

    /**
     * SOLDIER-FIX1 (review L1): how far from (px, pz) along the unit direction (lx, lz) the ray leaves the box (horizontal);
     * 0 when the point is outside the box already.
     */
    public static double exit(double px, double pz, double lx, double lz, double minX, double minZ, double maxX, double maxZ) {
        if (px < minX || px > maxX || pz < minZ || pz > maxZ) return 0;
        double t = Double.MAX_VALUE;
        if (lx > 1e-9) t = Math.min(t, (maxX - px) / lx);
        if (lx < -1e-9) t = Math.min(t, (minX - px) / lx);
        if (lz > 1e-9) t = Math.min(t, (maxZ - pz) / lz);
        if (lz < -1e-9) t = Math.min(t, (minZ - pz) / lz);
        return t == Double.MAX_VALUE ? 0 : Math.max(0, t);
    }

    /** Points within r (horizontal) of (x, z). */
    public static int count(double[][] pts, double x, double z, double r) {
        int n = 0;
        if (pts != null) for (double[] p : pts) if (p != null && Math.hypot(p[0] - x, p[2] - z) <= r) n++;
        return n;
    }
}
