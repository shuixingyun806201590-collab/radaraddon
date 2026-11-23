package com.yourname.radaraddon.campaign;

import java.util.Random;

/**
 * ZONE-1 (PL-028, user 11-23 "1甲 2:3KM 离出生点5KM"): a new campaign's one control zone. Pure: no Minecraft class, tested offline by
 * tools/ai/test_campaign_single_zone.py.
 * <p>
 * A right triangle in the far corner of one quadrant round the spawn S: legs {@link #LEG} along the axes, the hypotenuse facing S with its
 * midpoint {@link #NEAR} from S. Right-angle vertex V = S + (NEAR/sqrt2 + LEG/2)(qx, qz), A = V - LEG(qx, 0), B = V - LEG(0, qz).
 * The 12 polygon points of {@link CampaignRegion} (save format unchanged): A, 3 quarter points A->V, V, 3 on V->B, B, 3 on B->A.
 * <p>
 * Quadrant index q: qx = +1 for q 0 and 2, -1 for 1 and 3; qz = +1 for q 0 and 1, -1 for 2 and 3.
 */
public final class CampaignSingleZone {
    private CampaignSingleZone() {}

    public static final int LAYOUT_FOUR = 0, LAYOUT_SINGLE = 1;
    public static final double LEG = 3000, NEAR = 5000;
    /** How far outside its edges a region file still counts as touching a quadrant's triangle. */
    public static final double PAD = 256;
    /** Region files are 32 x 32 chunks. */
    public static final int REGION_BLOCKS = 512;
    static final long QUADRANT_SALT = 0x5A4F4E45314C4159L;

    /** Combat nodes (ids 0..8) and the one engineer depot (id 12). Towns are not nodes (ZONE-2). */
    public static final int COMBAT = 9, DEPOT_ID = 12;
    /** Node spacing inside the triangle (the four zones keep 2200; relocation already allows 600). */
    public static final double NODE_SPACING = 600;
    public static final int WANT_PAC = 4, WANT_RADAR = 2, WANT_STRIKE = 2, WANT_COASTAL = 1;

    public static int qx(int q) { return (q & 1) == 0 ? 1 : -1; }
    public static int qz(int q) { return (q & 2) == 0 ? 1 : -1; }

    /** Distance along each axis from the spawn to the right-angle vertex (about 5036). */
    public static double reach() { return NEAR / Math.sqrt(2) + LEG / 2.0; }

    /** {A, V, B} as {x, z} pairs. */
    public static double[][] corners(double sx, double sz, int q) {
        double vx = sx + reach() * qx(q), vz = sz + reach() * qz(q);
        return new double[][]{{vx - LEG * qx(q), vz}, {vx, vz}, {vx, vz - LEG * qz(q)}};
    }

    /** The 12 polygon points: {xs[12], zs[12]}. */
    public static double[][] polygon(double sx, double sz, int q) {
        double[][] c = corners(sx, sz, q);
        double[] xs = new double[12], zs = new double[12];
        for (int side = 0; side < 3; side++) {
            double[] from = c[side], to = c[(side + 1) % 3];
            for (int k = 0; k < 4; k++) {
                double t = k / 4.0;
                xs[side * 4 + k] = from[0] + (to[0] - from[0]) * t;
                zs[side * 4 + k] = from[1] + (to[1] - from[1]) * t;
            }
        }
        return new double[][]{xs, zs};
    }

    /** Point in polygon, the same rule as {@link CampaignRegion#contains} without its exclusions. */
    public static boolean inside(double[] xs, double[] zs, double px, double pz) {
        boolean in = false;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++)
            if ((zs[i] > pz) != (zs[j] > pz) && px < (xs[j] - xs[i]) * (pz - zs[i]) / (zs[j] - zs[i]) + xs[i]) in = !in;
        return in;
    }

    /** A uniformly random point inside the triangle (node siting draws from here instead of a ring round a far zone centre). */
    public static double[] sample(double[] xs, double[] zs, Random r) {
        double u = r.nextDouble(), v = r.nextDouble();
        if (u + v > 1) { u = 1 - u; v = 1 - v; }
        // A = point 0, V = point 4, B = point 8
        return new double[]{xs[0] + (xs[4] - xs[0]) * u + (xs[8] - xs[0]) * v, zs[0] + (zs[4] - zs[0]) * u + (zs[8] - zs[0]) * v};
    }

    public static double[] centroid(double[] xs, double[] zs) {
        return new double[]{(xs[0] + xs[4] + xs[8]) / 3, (zs[0] + zs[4] + zs[8]) / 3};
    }

    /** Region file r.X.Z.mca -> {X, Z}, or null for any other name. */
    public static int[] regionFile(String name) {
        if (name == null || !name.startsWith("r.") || !name.endsWith(".mca")) return null;
        String[] p = name.substring(2, name.length() - 4).split("\\.");
        if (p.length != 2) return null;
        try { return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])}; } catch (NumberFormatException e) { return null; }
    }

    /** How many of the given region files touch each quadrant's triangle (edges padded by {@link #PAD}). */
    public static int[] mcaCounts(double sx, double sz, Iterable<String> names) {
        int[] counts = new int[4];
        double[][][] tri = new double[4][][];
        for (int q = 0; q < 4; q++) tri[q] = corners(sx, sz, q);
        for (String name : names) {
            int[] rf = regionFile(name);
            if (rf == null) continue;
            double x0 = (double) rf[0] * REGION_BLOCKS, z0 = (double) rf[1] * REGION_BLOCKS;
            for (int q = 0; q < 4; q++) if (touches(tri[q], x0, z0, x0 + REGION_BLOCKS, z0 + REGION_BLOCKS, PAD)) counts[q]++;
        }
        return counts;
    }

    /** Does the square [x0,x1]x[z0,z1] come within pad of the triangle? */
    static boolean touches(double[][] t, double x0, double z0, double x1, double z1, double pad) {
        double minX = Math.min(t[0][0], Math.min(t[1][0], t[2][0])), maxX = Math.max(t[0][0], Math.max(t[1][0], t[2][0]));
        double minZ = Math.min(t[0][1], Math.min(t[1][1], t[2][1])), maxZ = Math.max(t[0][1], Math.max(t[1][1], t[2][1]));
        if (x1 < minX - pad || x0 > maxX + pad || z1 < minZ - pad || z0 > maxZ + pad) return false;
        double[] tx = {t[0][0], t[1][0], t[2][0]}, tz = {t[0][1], t[1][1], t[2][1]};
        double[][] sq = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
        for (double[] c : sq) if (inside(tx, tz, c[0], c[1])) return true;
        for (double[] v : t) if (v[0] >= x0 && v[0] <= x1 && v[1] >= z0 && v[1] <= z1) return true;
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 4; j++)
                if (segmentDistance(t[i], t[(i + 1) % 3], sq[j], sq[(j + 1) % 4]) <= pad) return true;
        return false;
    }

    static double segmentDistance(double[] a, double[] b, double[] c, double[] d) {
        if (crosses(a, b, c, d)) return 0;
        return Math.min(Math.min(pointSegment(a, c, d), pointSegment(b, c, d)), Math.min(pointSegment(c, a, b), pointSegment(d, a, b)));
    }

    private static double cross(double[] o, double[] a, double[] b) { return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]); }

    private static boolean crosses(double[] a, double[] b, double[] c, double[] d) {
        double d1 = cross(c, d, a), d2 = cross(c, d, b), d3 = cross(a, b, c), d4 = cross(a, b, d);
        return (d1 > 0) != (d2 > 0) && (d3 > 0) != (d4 > 0) && d1 != 0 && d2 != 0 && d3 != 0 && d4 != 0;
    }

    static double pointSegment(double[] p, double[] a, double[] b) {
        double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz;
        double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / l2));
        return Math.hypot(p[0] - a[0] - t * dx, p[1] - a[1] - t * dz);
    }

    /** The quadrant: among those whose triangle touches the fewest region files, one picked by the world seed. */
    public static int pickQuadrant(int[] counts, long seed) {
        int min = Integer.MAX_VALUE;
        for (int c : counts) min = Math.min(min, c);
        int[] pool = new int[4];
        int n = 0;
        for (int q = 0; q < 4; q++) if (counts[q] == min) pool[n++] = q;
        // mixed first: nearby seeds gave java.util.Random nearly the same first draw (see CampaignRuntime.mix)
        return pool[new Random(mix(seed ^ QUADRANT_SALT)).nextInt(n)];
    }

    static long mix(long z) { z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L; z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL; return z ^ (z >>> 31); }

    /**
     * The type the zone still lacks, in the fixed order PAC, RADAR, STRIKE, COASTAL; null when its nine combat nodes are all there.
     * Counts include destroyed nodes (a destroyed node keeps its slot). {@code noCoast}: the zone has no coast, so its coastal battery
     * becomes a fifth PAC.
     */
    public static String nextType(int pac, int radar, int strike, int coastal, boolean noCoast) {
        if (pac < WANT_PAC + (noCoast ? WANT_COASTAL : 0)) return "PAC";
        if (radar < WANT_RADAR) return "RADAR";
        if (strike < WANT_STRIKE) return "STRIKE";
        if (!noCoast && coastal < WANT_COASTAL) return "COASTAL";
        return null;
    }
}
