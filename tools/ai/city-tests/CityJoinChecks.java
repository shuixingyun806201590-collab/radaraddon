import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-16 gates (user 11-03 screenshots: "路与路之间的衔接不是很好" - a side street meeting the main street over a corner of bare
 * earth; on a hill doors high over the street with earth and grass steps under them), from the plan and the terrain only:
 * every one-block rise between two street cells has a slab on its lower side; no dry, unbuilt cell inside the town is left as a slot
 * between streets on opposite sides, or in a corner where streets of different levels meet (a deep hole or a high bank excepted); no earth shows in the face of a street or a lot standing two
 * or more over its neighbour; no door opens onto a drop of two or more. CITY-26 (in the game, user 11-05, two streets meeting at
 * different heights: "路面有一半是用不了的"): steps of two and more between neighbouring street cells in 1 of 300 street cells at most
 * (a house's front path, a stoep, a quay's edge; streets meeting ramp to each other).
 */
final class CityJoinChecks {
    static final int[][] D = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    static boolean solid(String b) {
        return b != null && !CityInteriorChecks.open(b);
    }

    /** The top of what stands in a column (the plan's highest solid block, or the ground where the plan has nothing there), from y down. */
    static int surface(CityChecks.Scene s, CityPlan plan, int x, int z, int from) {
        int g = s.ground(x, z);
        for (int y = Math.max(from, g); y > g - 24; y--) {
            String b = plan.get(x, y, z);
            if (b == null ? y <= g : solid(b) || b.contains("_slab[")) return y;
        }
        return g - 24;
    }

    static boolean earth(CityChecks.Scene s, CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b == null) return y <= s.ground(x, z);
        return b.equals("minecraft:dirt") || b.startsWith("minecraft:grass_block") || b.equals("minecraft:coarse_dirt");
    }

    /** {rises without slab, pockets, earth faces, doors over a drop}, with a few examples. */
    static int[] measure(CityChecks.Scene s, CityParams p, CityPlan plan, List<String> where) {
        int[] m = new int[5];
        // the lots' floors by cell
        Map<Long, Integer> lotTop = new HashMap<>();
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) for (long c : h.cells) lotTop.put(c, h.floor - 1);
            else for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) lotTop.put(CityPlan.cell(x, z), h.floor - 1);
        }
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            for (int[] d : D) {
                Integer nb = plan.street.get(CityPlan.cell(x + d[0], z + d[1]));
                if (nb != null && nb == lev + 1) {
                    String up = plan.get(x, lev + 1, z);
                    if (up == null || up.endsWith(":air")) { m[0]++; if (where.size() < 6) where.add("rise " + x + "," + lev + "," + z); }
                    break;
                }
            }
        }
        double r = p.radius;
        Set<Long> pockets = new HashSet<>();
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            for (int[] d : D) {
                int qx = x + d[0], qz = z + d[1];
                long q = CityPlan.cell(qx, qz);
                if (plan.street.containsKey(q) || plan.lots.contains(q) || lotTop.containsKey(q) || s.wet(qx, qz) || Math.hypot(qx - s.cx, qz - s.cz) > r - 2 || pockets.contains(q)) continue;
                List<Integer> ls = new ArrayList<>();
                for (int[] d2 : D) { Integer sl = plan.street.get(CityPlan.cell(qx + d2[0], qz + d2[1])); if (sl != null) ls.add(sl); }
                if (ls.size() < 2) continue;
                int lo = Collections.min(ls), hi = Collections.max(ls), mid = (lo + hi) / 2, gr = s.ground(qx, qz);
                if (gr - mid > p.blendCut || mid - gr > p.blendFill) continue;   // a deep hole or a high bank: graded, not paved
                boolean slot = (plan.street.containsKey(CityPlan.cell(qx + 1, qz)) && plan.street.containsKey(CityPlan.cell(qx - 1, qz)))
                        || (plan.street.containsKey(CityPlan.cell(qx, qz + 1)) && plan.street.containsKey(CityPlan.cell(qx, qz - 1)));
                if (!slot && hi == lo) continue;                                  // a notch of a street's stepped edge: graded ground
                String top = plan.get(qx, surface(s, plan, qx, qz, mid + 8), qz);
                if (top != null && !top.contains("grass") && !top.contains("dirt")) continue;   // something built there (a garden, a monument)
                pockets.add(q);
                if (where.size() < 12) where.add("pocket " + qx + "," + qz);
            }
        }
        m[1] = pockets.size();
        // earth in the face of a street or a lot two or more over its neighbour
        Map<Long, Integer> tops = new HashMap<>(lotTop);
        tops.putAll(plan.street);
        for (Map.Entry<Long, Integer> e : tops.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), top = e.getValue();
            if (s.wet(x, z) || Math.hypot(x - s.cx, z - s.cz) > r - 1) continue;
            for (int[] d : D) {
                int qx = x + d[0], qz = z + d[1];
                if (s.wet(qx, qz) || plan.ponds.contains(CityPlan.cell(qx, qz))) continue;
                Integer qt = tops.get(CityPlan.cell(qx, qz));
                int low = qt != null ? qt : surface(s, plan, qx, qz, top);
                // CITY-35: a block standing on the neighbour (a two-level quay's kerb over its paving) covers the face that high
                while (low + 1 < top) { String nb = plan.get(qx, low + 1, qz); if (nb == null || nb.endsWith(":air") || nb.contains("water")) break; low++; }
                if (low > top - 2) continue;
                for (int y = low + 1; y < top; y++) if (earth(s, plan, x, y, z)) { m[2]++; if (where.size() < 18) where.add("earth face " + x + "," + y + "," + z); }
            }
        }
        // CITY-26 (in the game, user 11-05: two streets meeting at different heights, a wall of masonry and steps across half the
        // carriageway: "路面有一半是用不了的"): neighbouring street cells two and more apart
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
                Integer nb = plan.street.get(CityPlan.cell(x + d[0], z + d[1]));
                if (nb == null || Math.abs(nb - lev) < 2) continue;
                if (plan.bridge.contains(e.getKey()) != plan.bridge.contains(CityPlan.cell(x + d[0], z + d[1]))) continue;   // a bridge's deck over a street under it
                long hi = nb > lev ? CityPlan.cell(x + d[0], z + d[1]) : e.getKey(), lo = nb > lev ? e.getKey() : CityPlan.cell(x + d[0], z + d[1]);
                if (plan.quayWall.contains(hi) && plan.lowerQuay.contains(lo)) continue;   // CITY-29: the wall between the quay's two levels (CityPortChecks)
                m[4]++;
                if (where.size() < 30) where.add("street step " + Math.abs(nb - lev) + " at " + x + "," + z + (System.getProperty("city.why") != null ? " " + lev + "/" + nb + " kind " + plan.streetKind.get(e.getKey()) + "/" + plan.streetKind.get(CityPlan.cell(x + d[0], z + d[1])) + (plan.quay.contains(e.getKey()) ? " quay" : "") + (plan.harbour.contains(e.getKey()) ? " harbour" : "") + (plan.bridge.contains(e.getKey()) ? " bridge" : "") + " d" + d[0] + d[1] : ""));
            }
        }
        // doors onto a drop of two or more
        List<int[]> doors = new ArrayList<>();
        plan.forEach((x, y, z, id) -> { if (id.contains("_door[") && id.contains("half=lower") && !id.contains("trapdoor")) doors.add(new int[]{x, y, z}); });
        for (int[] dp : doors) {
            String st = plan.get(dp[0], dp[1], dp[2]);
            int f = CityInteriorChecks.dir(st);
            if (f < 0) continue;
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                int ax = dp[0] + D[f][0] * sgn, az = dp[2] + D[f][1] * sgn;
                boolean floor1 = standOn(s, plan, ax, dp[1] - 1, az), floor2 = standOn(s, plan, ax, dp[1] - 2, az);
                if (!floor1 && !floor2) { m[3]++; if (where.size() < 24) where.add("door over a drop " + dp[0] + "," + dp[1] + "," + dp[2]); }
            }
        }
        return m;
    }

    static boolean standOn(CityChecks.Scene s, CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b == null) return y <= s.ground(x, z);
        return solid(b) || b.contains("_slab[") || b.contains("_stairs[");
    }

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        List<String> where = new ArrayList<>();
        int[] m = measure(s, p, plan, where);
        String n = s.name;
        System.out.println("  " + n + " joins: rises without slab " + m[0] + ", pockets " + m[1] + " of " + plan.street.size() + " street cells, earth faces " + m[2] + ", doors over a drop " + m[3] + ", street steps >= 2 " + m[4] + (m[4] > 0 ? " " + where.stream().filter(w -> w.startsWith("street step")).limit(System.getProperty("city.why") != null ? 30 : 4).collect(java.util.stream.Collectors.toList()) : ""));
        CityChecks.check(m[0] == 0, n + ": CITY-16 every one-block rise between streets has a slab (" + m[0] + " not" + (m[0] > 0 ? " " + where : "") + ")");
        CityChecks.check(m[1] <= plan.street.size() / 400, n + ": CITY-16 no pocket of earth between streets (" + m[1] + ", allowed " + plan.street.size() / 400 + ")");
        CityChecks.check(m[2] == 0, n + ": CITY-16 no earth in the face of a raised street or lot (" + m[2] + (m[2] > 0 ? " " + where : "") + ")");
        CityChecks.check(m[3] == 0, n + ": CITY-16 no door over a drop (" + m[3] + (m[3] > 0 ? " " + where : "") + ")");
        CityChecks.check(m[4] * 300 <= plan.street.size(), n + ": CITY-26 streets meet in steps of one (with a slab): steps of two and more between neighbouring street cells " + m[4] + " (allowed " + plan.street.size() / 300 + ")");
    }
}
