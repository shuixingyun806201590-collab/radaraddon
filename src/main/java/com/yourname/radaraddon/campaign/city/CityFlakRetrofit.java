package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S4a (user 11-06 "城镇防空圈"; "已建成的老城补建这几处阵地"): a town built before S4a gets its eight guns afterwards. Its
 * plan is not made again (an older planner's streets cannot be had back, and a builder never writes over what the town wrote), so
 * the positions go on the natural ground round it - rings from {@link #RING} past its rim out to {@link #RING_OUT}, the nearer first -
 * two heavy ones (CityFlak), then three light pairs, each picked farthest from those already placed (at least {@link #APART_HEAVY} /
 * {@link #APART} apart, closer before one goes missing), on dry ground whose columns lie within {@link #SLOPE} of the pit's level
 * (on hills, {@link #SLOPE_HILL}) and that nothing claims (roads, railway, other towns: {@link Keep}); the opening toward the town. The sites are saved once chosen, so the same positions are built again
 * after a restart ({@link #build}).
 */
public final class CityFlakRetrofit {
    private CityFlakRetrofit() {}

    /** How far past the rim the positions' middles lie (rings RING_STEP apart); how far apart; how much the ground under a pit may vary. */
    public static final int RING = 12, RING_OUT = 44, RING_STEP = 8, APART_HEAVY = 45, APART = 28, SLOPE = 3, SLOPE_HILL = 5;
    /** Candidates round the ring, one every this many degrees. */
    static final double STEP = 2.5;

    /** Columns a position may not take. */
    public interface Keep {
        boolean out(int x, int z);
    }

    /**
     * The sites {kind, x, z, level, toward x ×1000, toward z ×1000} round a town at (cx, cz) of this radius: 2 heavy, 3 light pairs
     * (fewer only where the ring has no room), in placing order.
     */
    public static List<int[]> sites(CityTerrain t, int cx, int cz, int radius, Keep keep) {
        List<int[]> out = new ArrayList<>();
        for (int kind = CityFlak.HEAVY; kind <= CityFlak.LIGHT; kind++) {
            double r = CityFlak.RADIUS[kind];
            int want0 = kind == CityFlak.HEAVY ? CityPlanner.TOWN_FLAK_HEAVY : CityPlanner.TOWN_FLAK_LIGHT;
            List<double[]> cand = new ArrayList<>();                  // {x, z, level, work (the farther ring, the more)}
            for (int slope : new int[]{SLOPE, SLOPE_HILL}) {
                if (cand.size() >= want0 * 4) break;                 // enough even ground: no steeper ground wanted
                cand.clear();
                for (int ring = radius + RING; ring <= radius + RING_OUT; ring += RING_STEP)
                    for (double a = 0; a < 360; a += STEP * (radius + RING) / ring) {
                        double ux = Math.cos(Math.toRadians(a)), uz = Math.sin(Math.toRadians(a));
                        int x0 = (int) Math.round(cx + ux * ring), z0 = (int) Math.round(cz + uz * ring);
                        int[] fit = fit(t, x0, z0, r, keep, slope);
                        if (fit != null) cand.add(new double[]{x0, z0, fit[0], fit[1] + 4.0 * (ring - radius - RING)});
                    }
            }
            int want = kind == CityFlak.HEAVY ? CityPlanner.TOWN_FLAK_HEAVY : CityPlanner.TOWN_FLAK_LIGHT, spread = kind == CityFlak.HEAVY ? APART_HEAVY : APART;
            for (int k = 0; k < want; k++) {
                double[] best = null;
                double bestD = -1;
                for (int tight = 0; tight < 3 && best == null; tight++) {
                    double apart = tight == 0 ? spread : tight == 1 ? spread / 2.0 : 2 * r + 2;
                    for (double[] c : cand) {
                        double d = Double.MAX_VALUE;
                        for (int[] s : out) d = Math.min(d, Math.hypot(c[0] - s[1], c[1] - s[2]));
                        if (out.isEmpty()) d = -c[3];                     // the first: the least earth moved
                        else if (d < apart) continue;
                        if (best == null || d > bestD) { bestD = d; best = c; }
                    }
                }
                if (best == null) break;
                double fx = cx - best[0], fz = cz - best[1], fl = Math.hypot(fx, fz);
                out.add(new int[]{kind, (int) best[0], (int) best[1], (int) best[2], (int) Math.round(fx / fl * 1000), (int) Math.round(fz / fl * 1000)});
            }
        }
        return out;
    }

    /** A pit of radius r at (x0, z0): {level, earth moved} on dry ground nothing claims, every column within slope of the level; else null. */
    static int[] fit(CityTerrain t, int x0, int z0, double r, Keep keep, int slope) {
        int n = (int) Math.ceil(r);
        List<Integer> lv = new ArrayList<>();
        for (int x = x0 - n; x <= x0 + n; x++)
            for (int z = z0 - n; z <= z0 + n; z++) {
                if (Math.hypot(x - x0, z - z0) > r + 1) continue;
                if (keep.out(x, z) || t.wet(x, z)) return null;
                lv.add(t.ground(x, z));
            }
        java.util.Collections.sort(lv);
        int lev = lv.get(lv.size() / 2), work = 0;
        for (int g : lv) { if (Math.abs(g - lev) > slope) return null; work += Math.abs(g - lev); }
        return new int[]{lev, work};
    }

    /**
     * The positions at these sites as a plan of blocks: each pit's earth filled up to its level and the air cleared over it (as the
     * planner does a town's), the position (CityFlak), its guns in {@link CityPlan#guns} and its site in {@link CityPlan#flak}.
     */
    public static CityPlan build(CityTerrain t, int cx, int cz, int radius, List<int[]> sites) {
        CityPlan plan = new CityPlan(cx, cz, radius);
        for (int[] s : sites) {
            int kind = s[0], x0 = s[1], z0 = s[2], lev = s[3];
            double fx = s[4] / 1000.0, fz = s[5] / 1000.0, r = CityFlak.RADIUS[kind];
            int n = (int) Math.ceil(r);
            for (int x = x0 - n; x <= x0 + n; x++)
                for (int z = z0 - n; z <= z0 + n; z++) {
                    if (Math.hypot(x - x0, z - z0) > r) continue;
                    int ground = t.ground(x, z);
                    for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:dirt");
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
                }
            int[] top = CityFlak.build(kind, plan, x0, z0, lev, fx, fz);
            plan.flak.add(new int[]{kind, x0, z0, lev, top[1]});
            for (int[] m : CityFlak.muzzles(kind, x0, z0, lev, fx, fz)) plan.guns.add(new int[]{m[0], m[1], m[2], kind, plan.flak.size() - 1});
        }
        plan.log.add("flak retrofit: " + plan.flak.size() + " positions, " + plan.guns.size() + " guns round the town");
        return plan;
    }
}
