package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PL-016 S4a (user 11-06 "城镇防空圈"): a town's air-defence guns as the campaign's shells see them - {x, y, z, kind, site} each,
 * {x, y, z} the muzzle (the air block over the barrel's top, its sky open: the barrels point straight up), kind {@link #HEAVY} a big
 * gun or {@link #LIGHT} an autocannon, site the position it stands in (a light pair two guns, a heavy position one). A gun's id is
 * its index in the list, the same every time for the same town.
 * <ul>
 * <li>a town planned since S4a: {@link CityPlan#guns};</li>
 * <li>a town built before (its plan not made again): {@link #fromBarrels}, from the barrels its builder wrote (its journal);</li>
 * <li>the capital built before S4a has 26 (6 heavy, 10 light pairs): {@link #enabled} fires 20, the heavy guns and the 7 light pairs
 * spread farthest; the rest stay ornaments.</li>
 * </ul>
 */
public final class CityGuns {
    private CityGuns() {}

    public static final int HEAVY = CityFlak.HEAVY, LIGHT = CityFlak.LIGHT;

    /** A heavy gun's barrel (CityFlak.BARREL, standing up). */
    public static boolean heavyBarrel(String id) {
        return id.startsWith("createbigcannons:steel_cannon_barrel") && id.contains("facing=up");
    }

    /** A light gun's last barrel section (CityFlak.AC_MUZZLE: flanged, standing up). */
    public static boolean lightMuzzle(String id) {
        return id.startsWith("createbigcannons:steel_autocannon_barrel") && id.contains("end=flanged") && id.contains("facing=up");
    }

    /**
     * The guns {x, y, z, kind, site} of the barrels a town was built with ({x, y, z, kind} each: every heavy barrel block, every light
     * gun's flanged section): a heavy gun's muzzle over its column's top barrel, a light gun's over its flanged section; in order of
     * kind, x, z; a light gun beside another at its height (a pair on one mount's position) shares its site, a heavy gun has its own.
     */
    public static List<int[]> fromBarrels(List<int[]> barrels) {
        Map<Long, int[]> heavyTop = new HashMap<>();
        List<int[]> guns = new ArrayList<>();
        for (int[] b : barrels) {
            if (b[3] == HEAVY) heavyTop.merge(CityPlan.cell(b[0], b[2]), new int[]{b[0], b[1], b[2]}, (p, q) -> p[1] >= q[1] ? p : q);
            else guns.add(new int[]{b[0], b[1] + 1, b[2], LIGHT, -1});
        }
        for (int[] t : heavyTop.values()) guns.add(new int[]{t[0], t[1] + 1, t[2], HEAVY, -1});
        guns.sort(Comparator.<int[]>comparingInt(g -> g[3]).thenComparingInt(g -> g[0]).thenComparingInt(g -> g[2]).thenComparingInt(g -> g[1]));
        int sites = 0;
        for (int i = 0; i < guns.size(); i++) {
            int[] g = guns.get(i);
            if (g[4] >= 0) continue;
            g[4] = sites;
            if (g[3] == LIGHT)
                for (int j = i + 1; j < guns.size(); j++) {
                    int[] o = guns.get(j);
                    if (o[4] < 0 && o[3] == LIGHT && o[1] == g[1] && Math.abs(o[0] - g[0]) + Math.abs(o[2] - g[2]) == 1) { o[4] = sites; break; }
                }
            sites++;
        }
        return guns;
    }

    /**
     * Which guns fire: every heavy gun's, and of the light pairs the {@code lightSites} spread farthest (each picked farthest from
     * the heavy positions and the pairs already picked; the first from the heavy ones). All of them when there are no more pairs.
     */
    public static boolean[] enabled(List<int[]> guns, int lightSites) {
        boolean[] on = new boolean[guns.size()];
        Map<Integer, double[]> where = new HashMap<>();                // site -> {x sum, z sum, guns, kind}
        for (int[] g : guns) where.merge(g[4], new double[]{g[0], g[2], 1, g[3]}, (p, q) -> new double[]{p[0] + q[0], p[1] + q[1], p[2] + q[2], p[3]});
        List<double[]> picked = new ArrayList<>();
        List<Integer> light = new ArrayList<>();
        for (Map.Entry<Integer, double[]> e : where.entrySet()) {
            double[] w = e.getValue();
            if (w[3] == HEAVY) picked.add(new double[]{w[0] / w[2], w[1] / w[2]});
            else light.add(e.getKey());
        }
        light.sort(Integer::compare);
        java.util.Set<Integer> chosen = new java.util.HashSet<>();
        if (light.size() <= lightSites) chosen.addAll(light);
        else
            for (int k = 0; k < lightSites; k++) {
                int best = -1;
                double bestD = -1;
                for (int s : light) {
                    if (chosen.contains(s)) continue;
                    double[] w = where.get(s);
                    double x = w[0] / w[2], z = w[1] / w[2], d = picked.isEmpty() ? 0 : Double.MAX_VALUE;
                    for (double[] q : picked) d = Math.min(d, Math.hypot(x - q[0], z - q[1]));
                    if (d > bestD) { bestD = d; best = s; }
                }
                chosen.add(best);
                double[] w = where.get(best);
                picked.add(new double[]{w[0] / w[2], w[1] / w[2]});
            }
        for (int i = 0; i < guns.size(); i++) on[i] = guns.get(i)[3] == HEAVY || chosen.contains(guns.get(i)[4]);
        return on;
    }

    /** The capital's light pairs that fire (S4a: 20 guns, its 6 heavy ones and 7 pairs). */
    public static final int CAPITAL_LIGHT_SITES = CityPlanner.FLAK_LIGHT;
}
