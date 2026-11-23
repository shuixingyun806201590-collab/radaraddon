package com.yourname.radaraddon.campaign;

import java.util.Random;

/**
 * ZONE-1 (PL-028; card v2, user 11-23 "不规则也行 ... 和之前四个控制区的面积加在一起差不多大"): a new campaign's one control zone. Pure: no
 * Minecraft class, no files, no config; tested offline by tools/ai/test_campaign_single_zone.py.
 * <p>
 * The zone depends on the world seed only ({@link #shape}), so world generation can compute the same polygon before any chunk is made
 * (ServerAboutToStart, worldGenOptions().seed()) and the campaign stores it in its {@link CampaignRegion} (12 points, save format
 * unchanged). An irregular 12-gon of {@link #AREA} whose nearest point is {@link #NEAR} from the world origin, in one quadrant.
 * <p>
 * The algorithm and constants are fixed: changing them would move the zone of existing worlds. A change needs a new shape version
 * kept beside this one.
 * <p>
 * Quadrant index q: qx = +1 for q 0 and 2, -1 for 1 and 3; qz = +1 for q 0 and 1, -1 for 2 and 3.
 */
public final class CampaignSingleZone {
    private CampaignSingleZone() {}

    public static final int LAYOUT_FOUR = 0, LAYOUT_SINGLE = 1;
    /** Shape version of this algorithm (logged; a different algorithm must take a new number). */
    public static final int SHAPE_VERSION = 1;
    /** About the four old zones together (each a 12-gon, radius 6200-7800: mean 147 km2, measured 11-23). */
    public static final double AREA = 590e6;
    /** Distance from the world origin to the nearest point of the zone. */
    public static final double NEAR = 5000;
    static final long SALT = 0x5A4F4E45314C4159L;
    static final double FACING_SPREAD = Math.toRadians(20), ANGLE_JITTER = Math.toRadians(8), RADIUS_MIN = .7, RADIUS_MAX = 1.3;

    /** Combat nodes (ids 0..8) and the one engineer depot (id 12). Towns are not nodes (ZONE-2). */
    public static final int COMBAT = 9, DEPOT_ID = 12;
    public static final int WANT_PAC = 4, WANT_RADAR = 2, WANT_STRIKE = 2, WANT_COASTAL = 1;

    public static int qx(int q) { return (q & 1) == 0 ? 1 : -1; }
    public static int qz(int q) { return (q & 2) == 0 ? 1 : -1; }

    /** The zone of one world. Immutable; arrays are copies. */
    public static final class Shape {
        private final double[] xs, zs;
        public final double cx, cz, area, near;
        public final int quadrant;
        Shape(double[] xs, double[] zs, double cx, double cz, double area, double near, int quadrant) {
            this.xs = xs; this.zs = zs; this.cx = cx; this.cz = cz; this.area = area; this.near = near; this.quadrant = quadrant;
        }
        public double[] xs() { return xs.clone(); }
        public double[] zs() { return zs.clone(); }
        public boolean contains(double x, double z) { return inside(xs, zs, x, z); }
    }

    /** The zone for a world seed (see the class comment). */
    public static Shape shape(long seed) {
        Random r = new Random(mix(seed ^ SALT));
        int q = r.nextInt(4);
        double phi = Math.atan2(qz(q), qx(q)) + (r.nextDouble() * 2 - 1) * FACING_SPREAD;
        double[] th = new double[12], f = new double[12];
        for (int i = 0; i < 12; i++) th[i] = phi + i * Math.PI / 6 + (r.nextDouble() * 2 - 1) * ANGLE_JITTER;
        for (int i = 0; i < 12; i++) f[i] = RADIUS_MIN + r.nextDouble() * (RADIUS_MAX - RADIUS_MIN);
        // area of the star polygon with radii s*f: s^2 * 1/2 sum f_i f_i+1 sin(th_i+1 - th_i)
        double unit = 0;
        for (int i = 0; i < 12; i++) { int j = (i + 1) % 12; unit += .5 * f[i] * f[j] * Math.sin(th[j] - th[i] + (j == 0 ? 2 * Math.PI : 0)); }
        double s = Math.sqrt(AREA / unit);
        double[] ox = new double[12], oz = new double[12];
        for (int i = 0; i < 12; i++) { ox[i] = s * f[i] * Math.cos(th[i]); oz[i] = s * f[i] * Math.sin(th[i]); }
        // centre C = d (cos phi, sin phi): the origin's distance to the polygon (0 while inside) grows with d; bisect it to NEAR
        double lo = 0, hi = 200_000, ux = Math.cos(phi), uz = Math.sin(phi);
        for (int k = 0; k < 80; k++) {
            double d = (lo + hi) / 2;
            if (distance(ox, oz, -d * ux, -d * uz) < NEAR) lo = d; else hi = d;
        }
        double d = hi, cx = d * ux, cz = d * uz;
        double[] xs = new double[12], zs = new double[12];
        for (int i = 0; i < 12; i++) { xs[i] = cx + ox[i]; zs[i] = cz + oz[i]; }
        return new Shape(xs, zs, cx, cz, area(xs, zs), distance(xs, zs, 0, 0), q);
    }

    /** Distance from (px, pz) to the polygon: 0 inside, else to the nearest edge. */
    public static double distance(double[] xs, double[] zs, double px, double pz) {
        if (inside(xs, zs, px, pz)) return 0;
        double best = Double.MAX_VALUE;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) {
            double ax = xs[j], az = zs[j], dx = xs[i] - ax, dz = zs[i] - az, l2 = dx * dx + dz * dz;
            double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));
            best = Math.min(best, Math.hypot(px - ax - t * dx, pz - az - t * dz));
        }
        return best;
    }

    /** Shoelace area (absolute). */
    public static double area(double[] xs, double[] zs) {
        double a = 0;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) a += xs[j] * zs[i] - xs[i] * zs[j];
        return Math.abs(a) / 2;
    }

    /** Point in polygon, the same rule as {@link CampaignRegion#contains} without its exclusions. */
    public static boolean inside(double[] xs, double[] zs, double px, double pz) {
        boolean in = false;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++)
            if ((zs[i] > pz) != (zs[j] > pz) && px < (xs[j] - xs[i]) * (pz - zs[i]) / (zs[j] - zs[i]) + xs[i]) in = !in;
        return in;
    }

    /** A uniformly random point inside the polygon (rejection in its bounding box: arithmetic only, no world access). */
    public static double[] sample(double[] xs, double[] zs, Random r) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < xs.length; i++) { minX = Math.min(minX, xs[i]); maxX = Math.max(maxX, xs[i]); minZ = Math.min(minZ, zs[i]); maxZ = Math.max(maxZ, zs[i]); }
        double x = minX, z = minZ;
        for (int k = 0; k < 64; k++) {
            x = minX + r.nextDouble() * (maxX - minX); z = minZ + r.nextDouble() * (maxZ - minZ);
            if (inside(xs, zs, x, z)) return new double[]{x, z};
        }
        return new double[]{x, z}; // never in practice (the polygon fills about half its box); the caller's contains() rejects it
    }

    /** Vertex mean (for messages; the zone is not convex, so this is only roughly central). */
    public static double[] centroid(double[] xs, double[] zs) {
        double x = 0, z = 0;
        for (int i = 0; i < xs.length; i++) { x += xs[i]; z += zs[i]; }
        return new double[]{x / xs.length, z / xs.length};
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
