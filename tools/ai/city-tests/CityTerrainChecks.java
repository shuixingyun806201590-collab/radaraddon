import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-26 gates (user 11-05, the real-terrain capitals: streets and lots cut into a hill as level shelves, its face standing 20 and
 * more high: "我更希望你是把山平缓一点 然后在上面盖有坡度的街道 ... 有河有水你直接搭桥就是了 ... 如果是湖泊的话也就是围起来加上栏杆罢了"),
 * from the plan and the terrain only. Inside the town (2 short of its radius), between two neighbouring dry columns neither of
 * which is under something built - nor both left as they lay (CITY-34) - (a house, a landmark, the fort, the station, the airport and its banks, a flak pit, a bridge, the harbour's
 * or the naval base's works): the ground's top (the column of earth, stone, masonry and paving standing on the ground below) differs by 16 at most;
 * by 10 or more in 0.3 % of the columns at most; where it differs by 4 or more the face is masonry (a retaining wall), not open
 * earth or the hill as it lay (0.05 % at most). On the shore of the town's open water each free dry column is walled and railed
 * (CityShores) or built on - a street, the airport's banks (2 % open at most) - and no shore column stands under the water's surface.
 */
final class CityTerrainChecks {
    static final java.util.regex.Pattern GROUND = java.util.regex.Pattern.compile("minecraft:([a-z_]*(dirt|grass_block|podzol|farmland|mycelium|moss_block|mud|sand|gravel|stone|cobblestone|andesite|granite|diorite|basalt|deepslate|bricks|terracotta|concrete|tiles|calcite|tuff|clay|snow_block|ice)(_slab)?)(\\[.*)?");

    static boolean ground(String b) {
        return GROUND.matcher(b).matches() && !b.contains("_wall") && !b.contains("_stairs");
    }

    static boolean earth(String b) {
        return b.equals("minecraft:dirt") || b.startsWith("minecraft:grass_block") || b.equals("minecraft:coarse_dirt") || b.startsWith("minecraft:podzol");
    }

    /**
     * The top of the ground in a column: from above, the first block of earth, stone, masonry or paving that is at the ground's
     * level or under it, or stands on another such block (an awning, a sill, a balcony or a deck over a gap is not ground; a stair
     * block a house left under the pavement does not cut the column).
     */
    static int top(CityChecks.Scene s, CityPlan plan, int x, int z) {
        int g = s.ground(x, z);
        for (int y = g + 60; y > g - 40; y--) {
            if (!solid(s, plan, x, y, z)) continue;
            boolean stands = true;                              // over the ground: solid all the way down to it (a lintel over a street is not)
            for (int k = y - 1; k > g && stands; k--) stands = solid(s, plan, x, k, z);
            if (stands) return y;
        }
        return g - 40;
    }

    static boolean solid(CityChecks.Scene s, CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b == null ? y <= s.ground(x, z) : ground(b);
    }

    /** What is built and is not the ground's: these columns are not measured. */
    static Set<Long> built(CityPlan plan) {
        Set<Long> b = new HashSet<>(plan.lots);
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) b.addAll(h.cells);
            else for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) b.add(CityPlan.cell(x, z));
        }
        b.addAll(plan.monument); b.addAll(plan.fortZone); b.addAll(plan.fort); b.addAll(plan.bridge); b.addAll(plan.harbour); b.addAll(plan.quay); b.addAll(plan.haven);
        b.addAll(plan.dock); b.addAll(plan.slipway); b.addAll(plan.breakwater); b.addAll(plan.pier); b.addAll(plan.navalPier); b.addAll(plan.moorings); b.addAll(plan.runway); b.addAll(plan.naval);
        if (plan.station != null) b.addAll(plan.station.zone());
        if (plan.airport != null) b.addAll(plan.airport.zone());
        b.addAll(plan.airportBanks.keySet());                  // the airport's earthworks: its own gates (a street laid beside them later meets them with a wall)
        b.addAll(plan.rail);                                   // CITY-28: the freight line's formation and its bridges over streets: CityFreightChecks
        for (int[] f : plan.flak) for (int x = f[1] - 8; x <= f[1] + 8; x++) for (int z = f[2] - 8; z <= f[2] + 8; z++) b.add(CityPlan.cell(x, z));
        return b;
    }

    /**
     * CITY-34: a column the town left as it lay (its grade given back: CityGrading.release) - known only with the ground as it lay;
     * a step between two such columns is the land's own, not the town's.
     */
    static boolean asItLay(CityTerrain s0, CityPlan plan, int x, int z) {
        if (s0 == null || plan.graded == null) return false;
        int l = plan.graded.at(x, z);
        return l == Integer.MIN_VALUE || l == s0.ground(x, z);
    }

    /** Open water (a river, a lake, the sea; not a puddle the town built over). */
    static boolean water(CityChecks.Scene s, CityPlan plan, int x, int z) {
        return s.water(x, z) > s.ground(x, z) && !plan.ponds.contains(CityPlan.cell(x, z));
    }

    /** {dry columns measured, drops >= 3, >= 10, the largest, faces >= 4 of open earth or ground, shore columns, open, under the water, plants left}. */
    static int[] measure(CityChecks.Scene s, CityParams p, CityPlan plan, List<String> where) {
        return measure(s, null, p, plan, where);
    }

    /**
     * As above; with the ground as it lay ({@code s0}) also the columns graded (cut or filled) where the plan leaves a block of what
     * grew there (from the lower of the two levels to 2 over the higher) as it was: grass and flowers in the air over a cut hilltop
     * (user 11-05, in the game).
     */
    static int[] measure(CityChecks.Scene s, CityTerrain s0, CityParams p, CityPlan plan, List<String> where) {
        Set<Long> built = built(plan);
        int R = p.radius - 2, cx = plan.cx, cz = plan.cz;
        Map<Long, Integer> tops = new HashMap<>();
        int[] m = new int[9];
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                if (Math.hypot(x - cx, z - cz) > R) continue;
                long c = CityPlan.cell(x, z);
                if (built.contains(c) || water(s, plan, x, z)) continue;
                m[0]++;
                int t = tops.computeIfAbsent(c, k -> top(s, plan, CityPlan.cellX(k), CityPlan.cellZ(k)));
                if (s0 != null && plan.graded != null) {
                    int g0 = s0.ground(x, z), l = plan.graded.at(x, z);
                    if (l != Integer.MIN_VALUE && l != g0) {               // graded: cut or filled
                        boolean left = false;
                        for (int y = Math.min(l, g0) + 1; y <= Math.max(l, g0) + 2 && !left; y++) left = plan.get(x, y, z) == null;
                        if (left) { m[8]++; if (where != null && m[8] <= 3) where.add("plants left at " + x + "," + z + " (ground " + g0 + " graded to " + l + ")"); }
                    }
                }
                for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
                    int qx = x + d[0], qz = z + d[1];
                    long q = CityPlan.cell(qx, qz);
                    if (Math.hypot(qx - cx, qz - cz) > R || built.contains(q) || water(s, plan, qx, qz)) continue;
                    if (asItLay(s0, plan, x, z) && asItLay(s0, plan, qx, qz)) continue;   // CITY-34: the ground the town left alone is not its face
                    int u = tops.computeIfAbsent(q, k -> top(s, plan, CityPlan.cellX(k), CityPlan.cellZ(k)));
                    int dd = Math.abs(t - u);
                    if (dd < 3) continue;
                    m[1]++;
                    if (dd >= 10) m[2]++;
                    if (dd > m[3]) { m[3] = dd; if (where != null) { where.removeIf(w0 -> w0.startsWith("largest")); where.add(0, "largest " + dd + " at " + x + "," + z + "/" + qx + "," + qz); } }
                    if (dd < 4) continue;
                    int hx = t > u ? x : qx, hz = t > u ? z : qz, lo = Math.min(t, u), hi = Math.max(t, u), g = s.ground(hx, hz);
                    boolean open = false;
                    for (int y = lo + 1; y < hi && !open; y++) {
                        String b = plan.get(hx, y, hz);
                        open = b == null ? y <= g : earth(b);
                    }
                    if (open) { m[4]++; if (where != null && m[4] <= 4) where.add("open face " + dd + " at " + hx + "," + hz + " under " + (hx == x && hz == z ? qx + "," + qz : x + "," + z)); }
                }
                // the shore: a dry column beside open water (CITY-35: the town's - a shore left as it lay beyond its uneven edge is not)
                if (asItLay(s0, plan, x, z) && !plan.footprint.isEmpty() && !plan.footprint.contains(c) && Math.hypot(x - cx, z - cz) > CityPlanner.edge(p, CityChecks.seedOf(s.name), cx, cz, s.entry, x, z)) continue;
                int w = Integer.MIN_VALUE;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (water(s, plan, x + d[0], z + d[1]) && !plan.bridge.contains(CityPlan.cell(x + d[0], z + d[1]))) w = Math.max(w, s.water(x + d[0], z + d[1]));
                if (w == Integer.MIN_VALUE) continue;
                m[5]++;
                boolean done = plan.embankment.contains(c) || plan.street.containsKey(c) || plan.airportBanks.containsKey(c)   // the airport's banks: its own lips and dams (TK-012)
                        || plan.rail.contains(c) || plan.railWorks.contains(c);   // CITY-35: the freight line on its bank along the water (a bay of the uneven edge)
                if (!done) { m[6]++; if (where != null && m[6] <= 3) where.add("open shore at " + x + "," + z + (System.getProperty("city.why") != null ? " (port water " + plan.portWater.contains(c) + ", ground " + s.ground(x, z) + ", top " + t + ", water " + w + ", block " + plan.get(x, t, z) + "/" + plan.get(x, t + 1, z) + ", emb " + plan.embankment.contains(c) + ", quay " + plan.quay.contains(c) + ", breakwater " + plan.breakwater.contains(c) + ", moles " + plan.moles.contains(c) + ", water beside " + w + ")" : "")); }
                if (t < w) { m[7]++; if (where != null && m[7] <= 3) where.add("shore under the water at " + x + "," + z + " (" + t + " < " + w + ")"); }
            }
        return m;
    }

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        gates(s, null, p, plan);
    }

    /** {@code s0}: the ground as it lay (the plants on ground cut or filled are checked); null leaves that out. */
    static void gates(CityChecks.Scene s, CityTerrain s0, CityParams p, CityPlan plan) {
        String n = s.name;
        List<String> where = new ArrayList<>();
        int[] m = measure(s, s0, p, plan, where);
        System.out.printf("  %s ground: %d dry columns, drops >= 3: %d, >= 10: %d, largest %d, open faces >= 4: %d; shore %d columns, %d open, %d under the water; plants left %d%s%n",
                n, m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8], where.isEmpty() ? "" : " (" + String.join("; ", where.subList(0, Math.min(4, where.size()))) + ")");
        CityChecks.check(m[3] <= 16 && m[2] * 1000 <= 3 * Math.max(1, m[0]), n + ": CITY-26 no cliffs in the town: drops between neighbouring columns 16 at most (" + m[3] + "), 10 and more in 0.3 % at most (" + m[2] + " of " + m[0] + ")");
        CityChecks.check(m[4] * 2000 <= Math.max(1, m[0]), n + ": CITY-26 a face of 4 and more is masonry, not open earth or the hill as it lay (" + m[4] + " open of " + m[0] + " columns, 0.05 % at most)");
        CityChecks.check(m[6] * 50 <= m[5] && m[7] == 0, n + ": CITY-26 the water's shore walled and railed or built on (" + m[6] + " of " + m[5] + " open, 2 % at most), none under the water (" + m[7] + ")");
        if (s0 != null) CityChecks.check(m[8] == 0, n + ": CITY-26 nothing that grew on ground cut or filled is left in the air (" + m[8] + " columns)");
    }
}
