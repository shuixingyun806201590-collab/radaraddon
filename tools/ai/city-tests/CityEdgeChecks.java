import com.yourname.radaraddon.campaign.city.*;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * CITY-34 gates (user 11-12: "城市边缘的过渡问题 现在看地图城市是很明显的规整圆形 这个需要研究怎么解决", "首都最明显 其他都还好",
 * "电车的铁轨上放的电线莫名其妙在地标上悬空"), from the plan and the ground as it lay:
 * <ol>
 * <li>the ground the town moves stays round what it builds: a column graded (cut or filled) by a block lies within
 * CityPlanner.RELEASE_NEAR of it (the grade is kept on beyond only where it lies 2 and more off the land: CityGrading.release) -
 * not anywhere in the disc;</li>
 * <li>the capital's outline is no circle: how far its houses reach, in 4-degree sectors round it, spreads (the middle half of the
 * sectors) by 4 % of its radius and more; CITY-35 (user 11-13 "其他城市边缘也做成不规则的"): a market town's too (v41) - no more
 * than 60 % of its sectors end within 3 blocks of the middle reach;</li>
 * <li>a tram's span wire (a chain 8 over the street) hangs from a mast at both ends - none over the square on nothing;</li>
 * <li>(user 11-12 "要么就是做一点城市边缘建筑 大农田或者农厂之类的") fields, pastures, orchards round the capital (CityFarms), on the land
 * as it lay and off the town's own ground, every crop on farmland, every ditch's water held.</li>
 * </ol>
 */
final class CityEdgeChecks {
    private CityEdgeChecks() {}

    static void gates(CityChecks.Scene s0, CityParams p, CityPlan plan) {
        String n = s0.name;
        if (plan.graded != null && p.version >= 40) {
            int[] m = moved(s0, plan);
            System.out.printf("  %s edge: %d columns graded by a block, %d of them farther than %d from what is built%n", n, m[0], m[1], CityPlanner.RELEASE_NEAR);
            CityChecks.check(m[1] == 0, n + ": CITY-34 the ground the town moves stays round what it builds (" + m[1] + " of " + m[0] + " columns graded by a block lie farther than " + CityPlanner.RELEASE_NEAR + " from it)");
        }
        if (p.capital) {
            double spread = outline(plan);
            System.out.printf("  %s outline: the houses' reach by sector spreads %.3f of the radius%n", n, spread);
            CityChecks.check(spread >= 0.04, n + ": CITY-34 the capital's outline is no circle (its houses' reach by sector spreads " + String.format("%.3f", spread) + " of its radius, 0.04 at least)");
        } else if (p.version >= 41) {
            int[] h = hug(plan);
            System.out.printf("  %s outline: %d of %d sectors end within 3 of the town's middle reach%n", n, h[0], h[1]);
            CityChecks.check(h[1] == 0 || h[0] * 10 <= h[1] * 6, n + ": CITY-35 a town's outline is no circle (" + h[0] + " of " + h[1] + " 4-degree sectors end within 3 blocks of the middle reach; 60 % at most, a round town 65-90 %)");
        }
        if (p.version >= 40) {
            int[] f = farms(s0, plan);
            System.out.printf("  %s fringe: %d farm columns, %d crops, %d ditch cells%n", n, plan.farm.size(), f[4], f[5]);
            if (p.capital) CityChecks.check(plan.farm.size() >= 2000 && f[4] > 0, n + ": CITY-34 fields, pastures and orchards round the capital (" + plan.farm.size() + " columns, " + f[4] + " crops; 2000 at least)");
            CityChecks.check(f[0] == 0, n + ": CITY-34 the fields lie on the land as it lay, off the town's ground (" + f[0] + " columns graded or the town's)");
            CityChecks.check(f[1] == 0 && f[2] == 0, n + ": CITY-34 every crop on farmland, every ditch's water held by the ground round it (" + f[1] + " crops not, " + f[2] + " ditch cells leaking)");
        }
        int[] w = spans(plan);
        CityChecks.check(w[1] == 0, n + ": CITY-34 every tram span wire hangs from two masts (" + w[1] + " of " + w[0] + " spans not" + (w[1] > 0 ? ", first at " + w[2] + "," + w[3] + "," + w[4] : "") + ")");
    }

    /**
     * {columns graded by a block, of them farther than CityPlanner.RELEASE_NEAR (8-neighbour steps) from what the town builds}:
     * beyond the ground kept round the town the grade is kept on only while it lies CityGrading.KEEP or more off the land
     * (CityGrading.release); a column graded by one block out there is the old disc's. What the town builds: the plan's own record
     * (CityPlan.footprint: every column it writes before the grade's and the fields') and the puddles the grade filled.
     */
    static int[] moved(CityChecks.Scene s0, CityPlan plan) {
        CityGrading.Surface g = plan.graded;
        Map<Long, Integer> dist = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        Set<Long> from = new HashSet<>(plan.footprint);
        from.addAll(plan.ponds);
        for (long c : from) { dist.put(c, 0); q.add(c); }
        while (!q.isEmpty()) {
            long c = q.poll();
            int d = dist.get(c);
            if (d >= CityPlanner.RELEASE_NEAR) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    long m = CityPlan.cell(x + dx, z + dz);
                    if (!dist.containsKey(m)) { dist.put(m, d + 1); q.add(m); }
                }
        }
        int graded = 0, beyond = 0;
        for (int x = g.x0; x < g.x0 + g.n; x++)
            for (int z = g.z0; z < g.z0 + g.n; z++) {
                int l = g.at(x, z), g0 = s0.ground(x, z);
                if (l == Integer.MIN_VALUE || l == g0 || s0.water(x, z) > g0 || Math.abs(l - g0) >= CityGrading.KEEP) continue;
                graded++;
                if (!dist.containsKey(CityPlan.cell(x, z))) beyond++;
            }
        return new int[]{graded, beyond};
    }

    /**
     * {farm columns on graded ground or on the town's own (a street, a lot, a house, the station's, the airport's ground), crops not
     * on farmland, ditch cells whose water could run off (a neighbour lower or open), -, crops, ditch cells}.
     */
    static int[] farms(CityChecks.Scene s0, CityPlan plan) {
        int[] m = new int[6];
        Set<Long> town = new HashSet<>(plan.street.keySet());
        town.addAll(plan.lots);
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) { town.addAll(h.cells); continue; }   // CITY-39: a turned house's own columns (its rect is only their bounds: its corners open ground)
            for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) town.add(CityPlan.cell(x, z));
        }
        if (plan.station != null) town.addAll(plan.station.zone());
        if (plan.airport != null) town.addAll(plan.airport.zone());
        town.addAll(plan.runway);
        for (long c : plan.farm) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), g = s0.ground(x, z);
            int l = plan.graded == null ? Integer.MIN_VALUE : plan.graded.at(x, z);
            if (town.contains(c) || (l != Integer.MIN_VALUE && l != g)) m[0]++;
            for (int y = g; y <= g + 2; y++) {
                String b = plan.get(x, y, z);
                if (b == null) continue;
                if (b.startsWith("minecraft:wheat") || b.startsWith("minecraft:carrots") || b.startsWith("minecraft:potatoes") || b.startsWith("minecraft:beetroots")) {
                    m[4]++;
                    String under = plan.get(x, y - 1, z);
                    if (under == null || !under.startsWith("minecraft:farmland")) m[1]++;
                }
                if (b.startsWith("minecraft:water") && y == g) {
                    m[5]++;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int qx = x + d[0], qz = z + d[1];
                        String side = plan.get(qx, g, qz);
                        boolean holds = side != null ? !side.equals(CityPlan.AIR) : s0.ground(qx, qz) >= g;
                        if (!holds) { m[2]++; break; }
                    }
                }
            }
        }
        return m;
    }

    /**
     * CITY-35: {sectors whose farthest column the town builds on (CityPlan.footprint: its streets, lots, houses, works - not the
     * grade's cut and fill, not its fields) lies within 3 of the middle sector's, sectors reaching past half the radius}: a town cut
     * off at its radius (or by any circle) ends at the same reach all round.
     */
    static int[] hug(CityPlan plan) {
        double[] reach = new double[90];
        for (long c : plan.footprint) {                              // what the town builds (not the grade's earthworks, not its fields)
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double d = Math.hypot(x - plan.cx, z - plan.cz);
            int k = Math.floorMod((int) Math.floor(Math.toDegrees(Math.atan2(z - plan.cz, x - plan.cx)) / 4), 90);
            if (d > reach[k]) reach[k] = d;
        }
        double[] r = Arrays.stream(reach).filter(v -> v > 0.5 * plan.radius).sorted().toArray();
        if (r.length == 0) return new int[]{0, 0};
        double mid = r[r.length / 2];
        int near = 0;
        for (double v : r) if (Math.abs(v - mid) <= 3) near++;
        return new int[]{near, r.length};
    }

    /** The middle half's spread of how far the houses reach, by 4-degree sector (sectors reaching 0.6 of the radius), over the radius. */
    static double outline(CityPlan plan) {
        double[] reach = new double[90];
        for (CityPlan.House h : plan.houses)
            for (int x = h.rect[0]; x <= h.rect[2]; x++)
                for (int z = h.rect[1]; z <= h.rect[3]; z++) {
                    double d = Math.hypot(x - plan.cx, z - plan.cz);
                    int k = Math.floorMod((int) Math.floor(Math.toDegrees(Math.atan2(z - plan.cz, x - plan.cx)) / 4), 90);
                    reach[k] = Math.max(reach[k], d);
                }
        double[] r = Arrays.stream(reach).filter(v -> v >= 0.6 * plan.radius).sorted().toArray();
        if (r.length < 8) return 0;
        return (r[r.length * 3 / 4] - r[r.length / 4]) / plan.radius;
    }

    /**
     * {span wires, of them not held by two masts, the first's x, y, z}: a span is the chains 8 over the street joined side by side
     * (8-neighbours: on a winding street a span steps across), held when masts' tops stand beside it (2 at least).
     */
    static int[] spans(CityPlan plan) {
        Set<Long> seen = new HashSet<>();
        int[] out = {0, 0, 0, 0, 0};
        plan.forEach((x, y, z, st) -> {
            if (!span(plan, x, y, z) || seen.contains(key3(x, y, z))) return;
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(new int[]{x, z});
            seen.add(key3(x, y, z));
            Set<Long> masts = new HashSet<>();
            int links = 0;
            while (!q.isEmpty()) {
                int[] c = q.poll();
                links++;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int qx = c[0] + dx, qz = c[1] + dz;
                        if (mast(plan, qx, y, qz)) masts.add(key3(qx, y, qz));
                        if (span(plan, qx, y, qz) && seen.add(key3(qx, y, qz))) q.add(new int[]{qx, qz});
                    }
            }
            if (links < 3) return;                                // a link of a contact wire's corner, not a span
            out[0]++;
            if (masts.size() < 2 && out[1]++ == 0) { out[2] = x; out[3] = y; out[4] = z; }
        });
        return out;
    }

    /** A chain 8 over the street's level in its column: a span wire's link. */
    static boolean span(CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b == null || !b.startsWith("minecraft:chain[")) return false;
        Integer lev = plan.street.get(CityPlan.cell(x, z));
        return lev != null && y == lev + 8;
    }

    static long key3(int x, int y, int z) {
        return ((long) (x & 0x3ffffff) << 38) | ((long) (z & 0x3ffffff) << 12) | (y & 0xfff);
    }

    static boolean chain(CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b != null && b.startsWith("minecraft:chain[");
    }

    static boolean mast(CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b != null && b.startsWith("minecraft:polished_blackstone_wall");
    }
}
