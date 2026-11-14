import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-37 gates (user 11-13 "研究一下怎么做 ... 工地建筑"): the town's building sites (CitySites) -
 * <ol>
 * <li>there are some: in every town with 3 lots and more that could take one (big enough, off the main street, not near the
 * middle) at least one; across the scenes every stage twice and more, the capital
 * three sites and more;</li>
 * <li>each within its lot and nothing of a house left on it (no furniture but the hut's, no door but the hut's);</li>
 * <li>everything on it stands: each block joined (any of the 26 round it) through the site's blocks to its ground; the scaffold's
 * boards on posts (a post within 2 along the front at the board's level or the one under it);</li>
 * <li>a pit shored (its sides planked from its floor to the yard) and its water held (water, a block or the ground on its four
 * sides and under it);</li>
 * <li>a way in: the gate in the hoarding opens onto the street at its level;</li>
 * <li>the stage shows: the pit's water, the piles' heads and driver, the walls short of the full height with their openings, the
 * rafters and the flag on a topped-out shell.</li>
 * </ol>
 */
final class CitySiteChecks {
    private CitySiteChecks() {}

    static final int[] SEEN = new int[CitySites.STAGES.length];
    static int capital, scenes;

    /** A new run of the scenes (CityChecks.run: production, then each mutant). */
    static void reset() {
        java.util.Arrays.fill(SEEN, 0);
        capital = 0;
        scenes = 0;
    }

    static boolean solid(String b) {
        return b != null && !b.equals(CityPlan.AIR) && !b.startsWith("minecraft:water");
    }

    static void gates(CityChecks.Scene s0, CityParams p, CityPlan plan) {
        if (p.version < 43) return;
        scenes++;
        if (plan.size() == 0) return;
        String n = s0.name;
        int[] bad = new int[8];
        List<String> where = new ArrayList<>();
        int[] stages = new int[CitySites.STAGES.length];
        for (CitySites.Site s : plan.sites) {
            stages[s.stage]++;
            SEEN[s.stage]++;
            int w = s.w(), d = s.d(), y0 = s.floor - 1, ylo = y0 - 5, yhi = s.floor + s.top + 2;
            // 2. nothing of a house: furniture and doors only the hut's
            int furn = 0, doors = 0;
            for (int u = 0; u < w; u++)
                for (int v = 0; v < d; v++)
                    for (int y = ylo; y <= yhi; y++) {
                        int x = s.x(u, v), z = s.z(u, v);
                        String b = plan.get(x, y, z);
                        if (b == null) continue;
                        if (CityInteriorChecks.furniture(b) != null) furn++;
                        if (b.contains("_door[") && b.contains("half=lower")) doors++;
                    }
            if (furn > 2 || doors > 1) { bad[0]++; where.add("house left on the lot " + s.x(0, 0) + "," + s.z(0, 0) + " (furniture " + furn + ", doors " + doors + ")"); }
            // 3. everything the site put up stands: joined (26 round) through its own blocks to its ground, or to a block not its own
            Set<Long> held = new HashSet<>();
            ArrayDeque<Long> q = new ArrayDeque<>();
            Set<Long> mine = new HashSet<>();
            for (long k : s.blocks) {
                int x = CityPlan.unpackX(k), y = CityPlan.unpackY(k), z = CityPlan.unpackZ(k);
                if (!solid(plan.get(x, y, z))) continue;
                mine.add(k);
                boolean seed = y <= y0;
                String under = plan.get(x, y - 1, z);
                if (under == null && y - 1 <= s0.ground(x, z)) seed = true;
                for (int[] dd : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                    long n2 = CityPlan.pack(x + dd[0], y + dd[1], z + dd[2]);
                    if (!s.blocks.contains(n2) && solid(plan.get(x + dd[0], y + dd[1], z + dd[2]))) seed = true;
                }
                if (seed && held.add(k)) q.add(k);
            }
            while (!q.isEmpty()) {
                long k = q.poll();
                int x = CityPlan.unpackX(k), y = CityPlan.unpackY(k), z = CityPlan.unpackZ(k);
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    long n2 = CityPlan.pack(x + dx, y + dy, z + dz);
                    if (mine.contains(n2) && held.add(n2)) q.add(n2);
                }
            }
            if (held.size() < mine.size()) {
                bad[1]++;
                List<String> loose = new ArrayList<>();
                for (long k : mine) if (!held.contains(k) && loose.size() < 4) loose.add(CityPlan.unpackX(k) + "," + CityPlan.unpackY(k) + "," + CityPlan.unpackZ(k) + " " + plan.get(CityPlan.unpackX(k), CityPlan.unpackY(k), CityPlan.unpackZ(k)));
                where.add("blocks hanging on nothing " + (mine.size() - held.size()) + " on the " + CitySites.STAGES[s.stage] + " site " + loose);
            }
            // 3b. the scaffold's boards on posts
            if (s.stage == CitySites.WALLS || s.stage == CitySites.TOPPED)
                for (int u = s.u0; u <= s.u1; u++)
                    for (int y = s.floor; y <= s.floor + s.top; y++) {
                        String b = plan.get(s.x(u, 2), y, s.z(u, 2));
                        if (b == null || !b.startsWith("minecraft:spruce_slab")) continue;
                        boolean post = false;
                        for (int du = -2; du <= 2 && !post; du++)
                            for (int dy = -1; dy <= 0 && !post; dy++) { String a = plan.get(s.x(u + du, 1), y + dy, s.z(u + du, 1)); if (a != null && a.startsWith("minecraft:spruce_fence")) post = true; }
                        if (!post) { bad[2]++; if (where.size() < 12) where.add("scaffold board on no post at " + s.x(u, 2) + "," + y + "," + s.z(u, 2)); }
                    }
            // 4. the pit shored, its water held
            if (s.stage == CitySites.PIT || s.stage == CitySites.PILES) {
                int open = 0;
                for (int u = s.u0; u <= s.u1; u++)
                    for (int v = s.v0; v <= s.v1; v++) {
                        if (u != s.u0 && u != s.u1 && v != s.v0 && v != s.v1) continue;
                        for (int y = y0 - 3; y <= y0; y++) { String b = plan.get(s.x(u, v), y, s.z(u, v)); if (b == null || !b.startsWith("minecraft:spruce_planks")) open++; }
                    }
                if (open > 0) { bad[3]++; where.add("pit not shored: " + open + " of its side cells"); }
            }
            int[] water = {0, 0};
            for (int u = 0; u < w; u++)
                for (int v = 0; v < d; v++)
                    for (int y = ylo; y <= y0; y++) {
                        int x = s.x(u, v), z = s.z(u, v);
                        String b = plan.get(x, y, z);
                        if (b == null || !b.startsWith("minecraft:water")) continue;
                        water[0]++;
                        for (int[] dd : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}}) {
                            String a = plan.get(x + dd[0], y + dd[1], z + dd[2]);
                            boolean ok = a == null ? y + dd[1] <= s0.ground(x + dd[0], z + dd[2]) : !a.equals(CityPlan.AIR);
                            if (!ok) water[1]++;
                        }
                    }
            if (water[1] > 0) { bad[4]++; where.add("pit water runs out at " + water[1] + " sides"); }
            // 5. the gate onto the street at its level
            boolean gate = false;
            for (int u = s.gate; u <= s.gate + 1; u++) {
                String g = plan.get(s.x(u, 0), s.floor, s.z(u, 0));
                if (g == null || !g.contains("fence_gate")) continue;
                int fx = s.x(u, 0) + (s.facing == 1 ? 1 : s.facing == 3 ? -1 : 0), fz = s.z(u, 0) + (s.facing == 0 ? -1 : s.facing == 2 ? 1 : 0);
                Integer lev = plan.street.get(CityPlan.cell(fx, fz));
                if (lev != null && Math.abs(lev - (s.floor - 1)) <= 1) gate = true;
            }
            if (!gate) { bad[5]++; where.add("no gate onto the street at " + s.x(0, 0) + "," + s.z(0, 0)); }
            // 6. the stage shows
            boolean shows;
            int[] got = {0, 0, 0};
            for (long k : s.blocks) {
                String b = plan.get(CityPlan.unpackX(k), CityPlan.unpackY(k), CityPlan.unpackZ(k));
                if (b == null) continue;
                if (b.startsWith("minecraft:water")) got[0]++;
                if (b.startsWith("minecraft:spruce_stairs")) got[1]++;
                if (b.endsWith("_wool")) got[2]++;
            }
            switch (s.stage) {
                case CitySites.PIT -> shows = got[0] > 0;
                case CitySites.PILES -> shows = got[0] == 0 && plan.get(s.x((s.u0 + s.u1) / 2, (s.v0 + s.v1) / 2), s.floor + 5, s.z((s.u0 + s.u1) / 2, (s.v0 + s.v1) / 2)) != null;
                case CitySites.WALLS -> shows = got[1] == 0 && s.top > 3;
                default -> shows = got[1] > 0 && got[2] >= 6;
            }
            if (!shows) { bad[6]++; where.add("the " + CitySites.STAGES[s.stage] + " site does not show its stage (" + Arrays.toString(got) + ")"); }
        }
        if (p.capital) capital += plan.sites.size();
        System.out.printf("  %s sites %s (pit, piles, walls, topped)%s%n", n, Arrays.toString(stages), where.isEmpty() ? "" : " " + where);
        if (plan.siteLots >= 3) CityChecks.check(!plan.sites.isEmpty(), n + ": CITY-37 a building site in a town with lots for one (" + plan.sites.size() + " sites, " + plan.siteLots + " lots that could take one)");
        CityChecks.check(bad[0] == 0, n + ": CITY-37 nothing of a house left on a site (" + bad[0] + ")");
        CityChecks.check(bad[1] == 0 && bad[2] == 0, n + ": CITY-37 everything on a site stands, the scaffold's boards on posts (" + bad[1] + " sites with blocks on nothing, " + bad[2] + " boards on no post)");
        CityChecks.check(bad[3] == 0 && bad[4] == 0, n + ": CITY-37 a pit shored, its water held (" + bad[3] + " pits open, " + bad[4] + " leaking)");
        CityChecks.check(bad[5] == 0, n + ": CITY-37 a gate onto the street (" + bad[5] + " sites without)");
        CityChecks.check(bad[6] == 0, n + ": CITY-37 the site shows its stage (" + bad[6] + " not)");
    }

    /** Across the scenes: every stage twice and more, the capital 3 sites and more. */
    static void across() {
        System.out.println("  sites by stage across the scenes " + Arrays.toString(SEEN) + ", the capital's " + capital);
        boolean all = true;
        for (int k : SEEN) if (k < 2) all = false;
        CityChecks.check(all && capital >= 3, "CITY-37 every stage of building site twice and more across the scenes " + Arrays.toString(SEEN) + ", the capital 3 and more (" + capital + ")");
    }

}
