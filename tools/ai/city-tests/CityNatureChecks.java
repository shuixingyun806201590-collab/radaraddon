import com.yourname.radaraddon.campaign.city.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CITY-36 gates (user 11-13 "研究一下怎么做自然景观 ... 学习一定要全面"): the land round the town as the biome round it has it
 * (CityNature; the scene's climate by its name: mc-desert a desert), from the plan and the ground as it lay:
 * <ol>
 * <li>nature only on the land the town left as it lay: not on its ground (what it builds, the grade it keeps), not on its fields;</li>
 * <li>what stands holds: every leaf persistent, every trunk on the ground or on its own trunk, every vine under a leaf, a cane on
 * soil beside water at its level, a lily pad on the water's surface, a cactus with air on its four sides and sand under it;</li>
 * <li>the biome's own: no leaves on dry land (desert, badlands) - in its nature or its fields' hedges and orchards -, no reeds or
 * pads in the snow, no cherry in a cold land's orchards; the turf on the ground the town cut or filled the land's (sand in a
 * desert, not grass);</li>
 * <li>there is some: trees in a temperate town's fringe and a row along its road out, reeds by a river town's water, boulders on a
 * hill town's slopes, dead bushes round a desert town, woods round a snowy, a jungle and a swamp town.</li>
 * </ol>
 * In CityChecks for its scenes; on its own ({@code main}) over every real site in city-tests/terrain too, the mutants by
 * {@code --mutation N} (tools/ai/test_city_nature.py).
 */
final class CityNatureChecks {
    private CityNatureChecks() {}

    /** Kinds a scene must show at least: {CityNature.KINDS index, count, ...}, by scene name. */
    static final Map<String, int[]> WANT = new HashMap<>();

    static {
        WANT.put("plain", new int[]{CityNature.WOOD, 10, CityNature.AVENUE, 5});
        WANT.put("mc-river", new int[]{CityNature.REED, 20});
        WANT.put("mc-hills", new int[]{CityNature.BOULDER, 3});
        WANT.put("mc-desert", new int[]{CityNature.DRY, 50});
        WANT.put("mc-snowy", new int[]{CityNature.WOOD, 10});
        WANT.put("mc-jungle", new int[]{CityNature.WOOD, 10});
        WANT.put("mc-swamp", new int[]{CityNature.WOOD, 10});
    }

    static void gates(CityChecks.Scene s0, CityParams p, CityPlan plan) {
        if (p.version < 42 || plan.size() == 0) return;
        String n = s0.name;
        int[] m = measure(s0, p, plan), counts = plan.natureCount;
        System.out.printf("  %s nature (%s): %s; %d columns, off the land %d, not holding %d, not the biome's %d, turf off %d, fields not the land's %d%n", n, CityNature.CLIMATES[p.climate],
                counts == null ? "-" : Arrays.toString(counts), plan.nature.size(), m[0], m[1], m[2], m[3], m[4]);
        CityChecks.check(m[0] == 0, n + ": CITY-36 nature only on the land as it lay, off the town's ground and its fields (" + m[0] + " columns not)");
        CityChecks.check(m[1] == 0, n + ": CITY-36 every tree, cane, pad, vine and cactus holds (" + m[1] + " not)");
        CityChecks.check(m[2] == 0 && m[3] == 0 && m[4] == 0, n + ": CITY-36 the biome's own plants and turf (" + m[2] + " plants not, " + m[3] + " turf columns not, " + m[4] + " field blocks not)");
        int[] want = WANT.get(n);
        if (want != null)
            for (int i = 0; i < want.length; i += 2) {
                int got = counts == null ? 0 : counts[want[i]];
                CityChecks.check(got >= want[i + 1], n + ": CITY-36 " + CityNature.KINDS[want[i]] + " round the town (" + got + ", " + want[i + 1] + " at least)");
            }
    }

    static final boolean DEBUG = System.getenv("CITY_DEBUG") != null;

    static void why(int[] m, int k, String what) {
        m[k]++;
        if (DEBUG && m[k] <= 12) System.out.println("    " + (k == 1 ? "not holding" : "not the biome's") + ": " + what);
    }

    static String bare(String st) {
        return st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
    }

    /** {nature columns off the land as it lay, blocks that do not hold, plants not the biome's, graded turf not the biome's, field blocks not the land's}. */
    static int[] measure(CityTerrain s0, CityParams p, CityPlan plan) {
        int[] m = new int[5];
        for (long c : plan.nature) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (s0.wet(x, z)) continue;                                     // a pad or weed on the water
            int g = s0.ground(x, z), l = plan.graded == null ? Integer.MIN_VALUE : plan.graded.at(x, z);
            if (plan.footprint.contains(c) || plan.farm.contains(c) || (l != Integer.MIN_VALUE && l != g)) m[0]++;
        }
        boolean dry = CityNature.dry(p.climate), cold = p.climate == CityNature.SNOWY || p.climate == CityNature.TAIGA;
        plan.forEach((x, y, z, st) -> {
            long c = CityPlan.cell(x, z);
            String b = bare(st);
            if (plan.farm.contains(c) && !plan.nature.contains(c)) {
                if (dry && b.endsWith("_leaves")) m[4]++;                  // a hedge or an orchard on dry land
                if (cold && b.startsWith("minecraft:cherry")) m[4]++;      // cherry in the snow
                return;
            }
            if (!plan.nature.contains(c)) return;
            if (b.endsWith("_leaves") && !st.contains("persistent=true")) why(m, 1, "leaf " + x + " " + y + " " + z);
            if (b.endsWith("_log")) {
                String under = plan.get(x, y - 1, z);
                boolean held = (under != null && !under.equals(CityPlan.AIR)) || y - 1 <= s0.ground(x, z);
                if (!held) why(m, 1, "log " + x + " " + y + " " + z + " over " + under + " ground " + s0.ground(x, z));
            }
            if (b.equals("minecraft:vine")) { String up = plan.get(x, y + 1, z); if (up == null || !up.contains("_leaves")) why(m, 1, "vine " + x + " " + y + " " + z + " under " + up); }
            if (b.equals("minecraft:sugar_cane")) {
                String under = plan.get(x, y - 1, z);
                if (under == null || !under.startsWith("minecraft:sugar_cane")) {   // the cane's foot: soil beside water at its level
                    boolean soil = under != null && (under.startsWith("minecraft:dirt") || under.startsWith("minecraft:grass_block") || under.startsWith("minecraft:sand") || under.startsWith("minecraft:mud") || under.startsWith("minecraft:red_sand"));
                    boolean water = false;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (s0.wet(x + d[0], z + d[1]) && s0.water(x + d[0], z + d[1]) == y - 1) water = true;
                    if (!soil || !water) why(m, 1, "cane " + x + " " + y + " " + z + " on " + under + " water beside " + water);
                }
            }
            if (b.equals("minecraft:lily_pad") && (!s0.wet(x, z) || s0.water(x, z) != y - 1)) why(m, 1, "pad " + x + " " + y + " " + z);
            if (b.equals("minecraft:seagrass") && (!s0.wet(x, z) || y > s0.water(x, z))) why(m, 1, "weed " + x + " " + y + " " + z);
            if (b.equals("minecraft:cactus")) {
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    String side = plan.get(x + d[0], y, z + d[1]);
                    if ((side != null && !side.equals(CityPlan.AIR)) || s0.ground(x + d[0], z + d[1]) >= y) { why(m, 1, "cactus " + x + " " + y + " " + z + " beside " + side + " ground " + s0.ground(x + d[0], z + d[1])); break; }
                }
                String under = plan.get(x, y - 1, z);
                if (under == null || !(under.startsWith("minecraft:sand") || under.startsWith("minecraft:cactus") || under.startsWith("minecraft:red_sand"))) why(m, 1, "cactus " + x + " " + y + " " + z + " on " + under);
            }
            if (dry && (b.endsWith("_leaves") || b.equals("minecraft:lily_pad") || b.equals("minecraft:vine"))) m[2]++;   // cane grows by a desert's water
            if (p.climate == CityNature.SNOWY && (b.equals("minecraft:sugar_cane") || b.equals("minecraft:lily_pad"))) m[2]++;
            if (!dry && (b.equals("minecraft:dead_bush") || b.equals("minecraft:cactus"))) m[2]++;
        });
        // the turf the town laid on the ground it cut, filled or sloped: the land's
        String turf = bare(CityNature.turf(p.climate));
        for (long k : plan.earthTurf) {
            String top = plan.get(CityPlan.unpackX(k), CityPlan.unpackY(k), CityPlan.unpackZ(k));
            if (top == null) continue;
            String b = bare(top);
            if ((b.equals("minecraft:grass_block") || b.equals("minecraft:sand") || b.equals("minecraft:red_sand")) && !b.equals(turf)) m[3]++;
        }
        return m;
    }

    /** On its own: every scene (CityChecks' and the real sites of terrain/) or those named; {@code --mutation N} a mutant. */
    public static void main(String[] a) throws Exception {
        CityTemplates.all();
        int mutation = 0;
        Set<String> only = new HashSet<>();
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals("--mutation")) mutation = Integer.parseInt(a[++i]);
            else only.add(a[i]);
        }
        List<CityChecks.Scene> scenes = new ArrayList<>(CityChecks.scenes());
        Set<String> have = new HashSet<>();
        for (CityChecks.Scene s : scenes) have.add(s.name);
        File[] extra = new File("tools/ai/city-tests/terrain").listFiles((d, n) -> n.startsWith("mc-") && n.endsWith(".bin.gz"));
        if (extra != null) {
            Arrays.sort(extra);
            for (File f : extra) if (!have.contains(f.getName().replace(".bin.gz", ""))) scenes.add(CityBlastChecks.wayIn(CityChecks.real(f.getName())));
        }
        for (CityChecks.Scene s : scenes) {
            if (!only.isEmpty() && !only.contains(s.name)) continue;
            CityParams p = CityRoofChecks.params(s);
            p.mutation = mutation;
            long t0 = System.nanoTime();
            CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
            if (plan.size() == 0) { System.out.println("  SKIP " + s.name + ": the plan comes out empty (the game gives the site up)"); continue; }
            System.out.printf("%-18s %-9s houses %3d farm %5d nature %5d  %d ms%n", s.name, CityNature.CLIMATES[p.climate], plan.houses.size(), plan.farm.size(), plan.nature.size(), (System.nanoTime() - t0) / 1_000_000);
            gates(s, p, plan);
        }
        System.out.println((CityChecks.failed == 0 ? "PASS" : "FAIL") + " CityNatureChecks checks=" + CityChecks.checks + " failed=" + CityChecks.failed);
        if (CityChecks.failed > 0) System.exit(1);
    }
}
