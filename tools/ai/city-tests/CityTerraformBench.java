import com.yourname.radaraddon.campaign.city.*;

import java.io.File;
import java.util.*;

/**
 * CITY-21 §11 (user 11-04 "你先跑几个测试和游戏模拟情况 包括极端环境 反正没有一个合适的地方就积极主动去改地形 改地形也要专门训练"):
 * the test command's capital on extreme ground, the game's way, offline. Each scene is a world in four zones (quadrants of 6000
 * round the player); the command is simulated as CampaignCities and CampaignCityBuild run it: CitySiting.capitalSite from where the
 * player stands (the facing west), the site's snapshot (CityHeights.span) read from the ground, CityPlanner.plan with the way in as
 * the road's end, and a plan without its airport (or empty) given up and the search run again clear of it, up to six times.
 * Then the plan is checked:
 * <ul>
 * <li>the capital stands, with its airport (and the airport gates of the city checks: runway, facilities, terminal, walk);</li>
 * <li>its banks (CityEarthworks) walkable: two fill or cut banks side by side, or a bank beside the field, one block apart at most;</li>
 * <li>no water let in: after the plan's writes, no water stands beside a worked column whose top is lower with air at the water's
 * height (the field, its banks, the ground the town levelled);</li>
 * <li>the banks' tops still the banks' (nothing of the town written over them).</li>
 * </ul>
 * Usage: java [-Dcity.blocks=dir] CityTerraformBench [scene,...]  (exit 1 on a failure). With city.blocks each airport and its
 * banks are written as "x y z state" lines for tools/ai/mc-render.
 */
public class CityTerraformBench {
    static int failed;
    static final List<String> report = new ArrayList<>();

    /** A check of the bench's own (the search, the tries); the bank checks go through CityChecks (CityAirportChecks.gates). */
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("  FAIL " + what); }
    }

    static double n(int x, int z, double scale, long seed) {
        return CityChecks.noise(x, z, scale, seed);
    }

    static CityChecks.Scene scene(String name, java.util.function.IntBinaryOperator ground, java.util.function.IntBinaryOperator water) {
        CityChecks.Scene s = new CityChecks.Scene(name, 0, 0, Math.PI, ground, null);
        s.waterF = water;
        return s;
    }

    /** Sea at 63 over ground below it. */
    static java.util.function.IntBinaryOperator sea(java.util.function.IntBinaryOperator g) {
        return (x, z) -> g.applyAsInt(x, z) < 63 ? 63 : Integer.MIN_VALUE;
    }

    static List<CityChecks.Scene> scenes() {
        List<CityChecks.Scene> out = new ArrayList<>();
        // jagged mountains: 140 blocks of relief, sea in the deepest valleys
        java.util.function.IntBinaryOperator peaks = (x, z) -> 70 + (int) Math.round(110 * (n(x, z, 170, 11) - 0.35) + 30 * (n(x, z, 37, 12) - 0.5));
        out.add(scene("peaks", peaks, sea(peaks)));
        // badlands mesas: terraces 16 high with sheer cliffs
        java.util.function.IntBinaryOperator mesa = (x, z) -> 70 + 16 * (int) Math.floor(4 * n(x, z, 110, 21)) + (int) Math.round(2 * n(x, z, 9, 22));
        out.add(scene("mesa", mesa, sea(mesa)));
        // swamp: ground round the sea level, every other patch a pool
        java.util.function.IntBinaryOperator swamp = (x, z) -> 61 + (int) Math.floor(4 * n(x, z, 13, 31));
        out.add(scene("swamp", swamp, sea(swamp)));
        // archipelago: islands in the sea, the player on one
        java.util.function.IntBinaryOperator isles = (x, z) -> Math.hypot(x, z) < 40 ? 66 : 38 + (int) Math.round(48 * n(x, z, 95, 41));
        out.add(scene("archipelago", isles, sea(isles)));
        // highland lakes: a plateau round 95 with lakes standing at 94 in it (higher than much of the field would be cut to)
        java.util.function.IntBinaryOperator lakeG = (x, z) -> {
            double m = n(x, z, 70, 51);
            return m > 0.62 ? 86 - (int) Math.round(30 * (m - 0.62)) : 92 + (int) Math.round(14 * n(x, z, 45, 52));
        };
        out.add(scene("highland-lakes", lakeG, (x, z) -> n(x, z, 70, 51) > 0.62 ? 94 : lakeG.applyAsInt(x, z) < 63 ? 63 : Integer.MIN_VALUE));
        // cliff coast: a plateau 35 over the sea, a sheer cliff, the player on the cliff top
        java.util.function.IntBinaryOperator cliff = (x, z) -> x > 140 + 25 * Math.sin(z / 60.0) ? 44 : 98 + (int) Math.round(6 * n(x, z, 30, 61));
        out.add(scene("cliff-coast", cliff, sea(cliff)));
        // canyon: a plateau cut by a gorge 40 deep with a river at its foot
        java.util.function.IntBinaryOperator canyonG = (x, z) -> {
            double d = Math.abs(z - 90 - 40 * Math.sin(x / 140.0));
            return d < 7 ? 58 : d < 30 ? 60 + (int) Math.round((d - 7) * 1.6) : 96 + (int) Math.round(4 * n(x, z, 25, 71));
        };
        out.add(scene("canyon", canyonG, (x, z) -> Math.abs(z - 90 - 40 * Math.sin(x / 140.0)) < 7 ? 63 : Integer.MIN_VALUE));
        // the player out at sea: the nearest land 900 away
        java.util.function.IntBinaryOperator open = (x, z) -> Math.hypot(x, z) < 900 ? 40 : 66 + (int) Math.round(18 * n(x, z, 60, 81));
        CityChecks.Scene o = scene("open-sea", open, sea(open));
        out.add(o);
        // everywhere hard: rough ground with lakes through it, all four zones alike (no ground as it is will do anywhere)
        java.util.function.IntBinaryOperator hardG = (x, z) -> {
            double m = n(x, z, 55, 91);
            int g = 80 + (int) Math.round(60 * (n(x, z, 80, 92) - 0.5) + 16 * (n(x, z, 19, 93) - 0.5));
            return m > 0.7 ? g - 12 : g;
        };
        out.add(scene("everywhere-hard", hardG, (x, z) -> n(x, z, 55, 91) > 0.7 ? hardG.applyAsInt(x, z) + 6 : hardG.applyAsInt(x, z) < 63 ? 63 : Integer.MIN_VALUE));
        return out;
    }

    /**
     * CITY-21 §11 regression on real terrain (terrain/mc-capital-knoll: vanilla 1.20.1, seed 20261104, the square round -8856,-9800,
     * which the capital simulation met): the capital planned there with its way in from the east, as the game had it. Its centre
     * stands on a knoll with a 9-block rise on the way in; the main street followed the contour round it until its steps ran out
     * (15 short, plan empty). Now it is laid to the centre, and the airport with it. CITY-24: planned at the radius it was saved with
     * (230, before CAPITAL_RADIUS became 260), as the game replans a capital saved before.
     */
    static void knoll() throws Exception {
        CityChecks.Scene s = CitySimulate.load(new File("tools/ai/city-tests/terrain/mc-capital-knoll.bin.gz"), "knoll");
        CityParams p = new CityParams();
        p.radius = 230;                                     // CITY-24: a capital saved before (CAPITAL_SAVED): its radius and way in kept
        p.capital = true;
        p.province = 0;
        CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.cx + 236, s.cz, s.ground(s.cx + 236, s.cz), 20261104L ^ 0xC17L);
        boolean main = plan.log.stream().noneMatch(l -> l.contains("no main street"));
        System.out.println("== knoll: " + plan.houses.size() + " houses, airport " + (plan.airport != null) + "; " + String.join(" | ", plan.log.stream().filter(l -> l.contains("main street")).toList()));
        check(main && plan.size() > 0 && plan.airport != null, "knoll: CITY-21 (11) the main street climbs to a centre on a knoll (it circled it), the capital and its airport planned (CITY-24: a capital of radius 230 saved before, replanned)");
        report.add("| knoll (real, fixed site) | 1 | - | " + s.cx + "," + s.cz + " | " + (plan.airport == null ? "none" : "level " + (plan.airport.floor - 1)) + " | " + summary(plan) + " | " + plan.airportBanks.size() + " | " + plan.houses.size() + " | - |");
    }

    /** The scene as the game reads it for the search: on the 8-block grid of CampaignCities.genTerrain (SEARCH_GRID). */
    static CityTerrain memo(CityTerrain t) {
        Map<Long, int[]> m = new java.util.concurrent.ConcurrentHashMap<>();   // the search reads it from several threads
        return new CityTerrain() {
            int[] at(int x, int z) { return m.computeIfAbsent(CityPlan.cell(x >> 3, z >> 3), k -> new int[]{t.ground(x & ~7, z & ~7), t.water(x & ~7, z & ~7)}); }
            public int ground(int x, int z) { return at(x, z)[0]; }
            public int water(int x, int z) { return at(x, z)[1]; }
            public int seaLevel() { return 63; }
        };
    }

    public static void main(String[] a) throws Exception {
        Set<String> only = a.length > 0 ? new HashSet<>(Arrays.asList(a[0].split(","))) : null;
        File blocks = System.getProperty("city.blocks") != null ? new File(System.getProperty("city.blocks")) : null;
        for (CityChecks.Scene s : scenes()) {
            if (only != null && !only.contains(s.name)) continue;
            run(s, blocks);
        }
        if (only == null || only.contains("knoll")) knoll();
        System.out.println();
        System.out.println("| scene | tries | stage | site (from the player) | airport | earthwork | banks | houses | search ms |");
        System.out.println("|---|---|---|---|---|---|---|---|---|");
        for (String r : report) System.out.println(r);
        System.out.println("terraform bench: failed=" + failed + " (CityChecks gates failed=" + CityChecks.failed + ")");
        System.exit(failed == 0 && CityChecks.failed == 0 ? 0 : 1);
    }

    static void run(CityChecks.Scene s, File blocks) throws Exception {
        System.out.println("== " + s.name);
        CityParams p = new CityParams();
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        p.province = 0;
        double[][] zx = new double[4][], zz = new double[4][];
        for (int k = 0; k < 4; k++) {                              // zone 0 holds the player (its corner at the player)
            int sx = (k & 1) == 0 ? 1 : -1, sz = (k & 2) == 0 ? 1 : -1;
            double x0 = s.cx - sx * 20, x1 = s.cx + sx * 3000, z0 = s.cz - sz * 20, z1 = s.cz + sz * 3000;
            zx[k] = new double[]{x0, x1, x1, x0};
            zz[k] = new double[]{z0, z0, z1, z1};
        }
        List<List<double[]>> avoid = List.of(List.of(), List.of(), List.of(), List.of());
        CityTerrain gen = memo(s);
        int[] failedSites = new int[0];
        double prefer = Math.PI;                                   // facing west
        long seed = 77L ^ 0xC17L;
        long ms = 0;
        for (int tries = 1; tries <= 6; tries++) {
            CitySiting.CapitalSearch prog = new CitySiting.CapitalSearch();
            long t0 = System.nanoTime();
            int[] pick = CitySiting.capitalSite(gen, p, s.cx, s.cz, prefer, zx, zz, new boolean[]{true, true, true, true}, avoid, -1, failedSites, prog);
            ms += (System.nanoTime() - t0) / 1_000_000;
            check(pick != null, s.name + ": the search finds a place for the capital (try " + tries + ", stage " + prog.stage + ")");
            if (pick == null) { report.add("| " + s.name + " | " + tries + " | none | - | - | - | - | - | " + ms + " |"); return; }
            int x = pick[0], z = pick[1], ex = x + pick[4], ez = z + pick[5];
            int span = CityHeights.span(p.radius);
            CityHeights h = new CityHeights(x - span / 2, z - span / 2, span, 63);
            for (int i = h.x0; i < h.x0 + h.size; i++) for (int j = h.z0; j < h.z0 + h.size; j++) h.set(i, j, s.ground(i, j), s.water(i, j));
            CityPlan plan = CityPlanner.plan(h, p, x, z, ex, ez, s.ground(ex, ez), seed);
            String air = String.join(" | ", plan.log.stream().filter(l -> l.contains("airport")).toList());
            System.out.println("  try " + tries + ": " + x + "," + z + " (" + (int) Math.hypot(x - s.cx, z - s.cz) + " away, zone " + pick[3] + (pick[7] == 1 ? ", ground to be made" : "")
                    + ") -> houses " + plan.houses.size() + ", blocks " + plan.size() + "; " + air + "; " + String.join("; ", plan.log.stream().filter(l -> l.startsWith("great port:") || l.startsWith("freight line")).toList()));
            if (plan.airport == null || plan.size() == 0 || plan.houses.size() < 50 && tries < 6) {   // CampaignCities.CAPITAL_MIN_HOUSES
                System.out.println("  given up: " + String.join("; ", plan.log.stream().filter(l -> l.contains("main street") || l.contains("airport")).toList()));
                failedSites = Arrays.copyOf(failedSites, failedSites.length + 2);
                failedSites[failedSites.length - 2] = x;
                failedSites[failedSites.length - 1] = z;
                continue;
            }
            CityChecks.Scene here = new CityChecks.Scene(s.name, x, z, Math.atan2(pick[5], pick[4]), s.ground, null);
            here.waterF = s.waterF;
            here = CityChecks.graded(here, plan);                  // CITY-26: the ground the town stands on
            int before = CityChecks.failed;
            CityAirportChecks.gates(here, p, plan);                // the airport's gates, its banks' among them
            CitySquareChecks.gates(here, p, plan);                 // CITY-24: the square and its landmark
            CityFlakChecks.gates(here, p, plan);                   // CITY-25: the anti-aircraft positions
            CityTerrainChecks.gates(here, s, p, plan);             // CITY-26: no cliffs, the shores walled, no plants left in the air
            check(CityChecks.failed == before, s.name + ": the airport gates of the city checks");
            String banks = summary(plan);
            String stage = pick[7] == 1 ? (pick[6] == 1 ? "made near" : "made in a zone") : pick[6] == 1 ? "near" : "zone";
            String tier = air.contains("ground made") ? "made" : air.contains("levelled harder") ? "harder" : "as it lies";
            report.add("| " + s.name + " | " + tries + " | " + stage + " | " + x + "," + z + " (" + (int) Math.hypot(x - s.cx, z - s.cz) + ") | level " + (plan.airport.floor - 1) + ", " + tier
                    + " | " + banks + " | " + plan.airportBanks.size() + " | " + plan.houses.size() + " | " + ms + " |");
            if (blocks != null) dump(s, plan, new File(blocks, s.name + "-airport.txt.gz"));
            return;
        }
        check(false, s.name + ": a capital with its airport within six tries");
        report.add("| " + s.name + " | 6 | failed | - | - | - | - | - | " + ms + " |");
    }

    /** The bank checks (walkable, no water let in, tops kept: CityChecks.check, called by CityAirportChecks.gates); a summary. */
    static String banks(CityChecks.Scene s, CityPlan plan) {
        CityAirport ap = plan.airport;
        Map<Long, Integer> field = new HashMap<>();
        for (int a = 0; a <= CityAirport.LEN; a++)
            for (int b = 0; b <= CityAirport.COURT_B1; b++)
                if (CityAirport.in(a, b)) field.put(CityPlan.cell(ap.x(a, b), ap.z(a, b)), ap.floor - 1);
        Map<Long, int[]> banks = plan.airportBanks;
        int steep = 0, lipsDams = 0, overwritten = 0;
        String firstSteep = "", firstOver = "";
        long filled = 0, cut = 0;
        for (Map.Entry<Long, int[]> e : banks.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            int[] r = e.getValue();
            if (r[1] == CityEarthworks.CUT) cut += r[2] - r[0]; else filled += Math.max(0, r[0] - r[2]);
            String topId = plan.get(x, r[0], z);
            boolean mine = topId != null && (topId.contains("grass_block") || topId.contains("cobblestone") || topId.contains("stone_bricks") || topId.contains("dirt") || topId.equals("minecraft:stone"));
            if (!mine) { overwritten++; if (firstOver.isEmpty()) firstOver = x + "," + r[0] + "," + z + " " + topId; }
            if (r[1] != CityEarthworks.FILL && r[1] != CityEarthworks.CUT) continue;
            for (int k = 0; k < 4; k++) {
                int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0);
                long nc = CityPlan.cell(nx, nz);
                int[] q = banks.get(nc);
                Integer f = field.get(nc);
                int other;
                if (q != null) { if (q[1] != CityEarthworks.FILL && q[1] != CityEarthworks.CUT) continue; other = q[0]; }
                else if (f != null) other = f;
                else continue;
                if (Math.abs(other - r[0]) > 1) {
                    boolean water = r[3] != Integer.MIN_VALUE || (q != null && q[3] != Integer.MIN_VALUE) || s.wet(nx, nz) || s.wet(x, z) || r[4] == 1 || q != null && q[4] == 1;
                    if (water) lipsDams++;                           // raised to hold water back: a step by design
                    else { steep++; if (firstSteep.isEmpty()) firstSteep = x + "," + z + " top " + r[0] + " beside " + other; }
                }
            }
        }
        CityChecks.check(steep == 0, s.name + ": CITY-21 (11) the banks walkable, one block between neighbours (" + steep + " steps" + (firstSteep.isEmpty() ? "" : ", first " + firstSteep) + ")");
        // the field meets the ground round it: a field cell's neighbour outside it (not a street's, nor written by anything but a bank)
        // stands within a block of the field's top
        int walls = 0;
        String firstWall = "";
        for (Map.Entry<Long, Integer> e : field.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), top = e.getValue();
            for (int k = 0; k < 4; k++) {
                int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0);
                long nc = CityPlan.cell(nx, nz);
                if (field.containsKey(nc) || s.wet(nx, nz) && !banks.containsKey(nc)) continue;
                boolean street = false;
                for (int dx = -2; dx <= 2 && !street; dx++) for (int dz = -2; dz <= 2 && !street; dz++) street = plan.street.containsKey(CityPlan.cell(nx + dx, nz + dz));
                if (street) continue;
                int[] r = banks.get(nc);
                int g = s.ground(nx, nz), other;
                if (r != null) { if (r[1] == CityEarthworks.DAM || r[4] == 1) continue; other = r[0]; }
                else {
                    boolean touched = false;
                    for (int y = g - 3; y <= g + 6 && !touched; y++) touched = plan.get(nx, y, nz) != null;
                    if (touched) continue;                              // something else of the town's there
                    other = g;
                }
                if (Math.abs(other - top) > 1) {
                    walls++;
                    if (firstWall.isEmpty()) {
                        CityAirport a = plan.airport;
                        int la = (nx - a.ox) * a.ux + (nz - a.oz) * a.uz, lb = (nx - a.ox) * a.vx + (nz - a.oz) * a.vz;
                        firstWall = nx + "," + nz + " at " + other + " beside the field at " + top + " (airport a " + la + " b " + lb + ", " + (r == null ? "no bank" : "bank " + Arrays.toString(r)) + ", "
                                + (int) Math.hypot(nx - s.cx, nz - s.cz) + " from the centre)";
                    }
                }
            }
        }
        CityChecks.check(walls == 0, s.name + ": CITY-21 (11) the field meets the ground round it, a block at most (" + walls + " walls" + (firstWall.isEmpty() ? "" : ", first " + firstWall) + ")");
        CityChecks.check(overwritten == 0, s.name + ": CITY-21 (11) the banks' tops kept (" + overwritten + " written over" + (firstOver.isEmpty() ? "" : ", first " + firstOver) + ")");
        // no water let in: the field's and the banks' columns, against their four neighbours, after the plan's writes
        Set<Long> cols = new HashSet<>(field.keySet());
        cols.addAll(banks.keySet());
        int spills = 0;
        String firstSpill = "";
        for (long c : cols) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int k = 0; k < 4; k++) {
                int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0);
                int w = waterTop(s, plan, nx, nz);
                if (w == Integer.MIN_VALUE) continue;
                if (waterTop(s, plan, x, z) != Integer.MIN_VALUE) continue;
                if (!air(s, plan, x, w, z)) continue;
                spills++;
                if (firstSpill.isEmpty()) {
                    int[] rb = banks.get(c), rn = banks.get(CityPlan.cell(nx, nz));
                    firstSpill = "water at " + nx + "," + w + "," + nz + " (natural ground " + s.ground(nx, nz) + " water " + s.water(nx, nz) + (rn == null ? "" : " bank " + Arrays.toString(rn)) + ") beside "
                            + x + "," + z + " (" + (field.containsKey(c) ? "field" : rb == null ? "natural" : "bank " + Arrays.toString(rb)) + ", ground " + s.ground(x, z) + ", at the water's height " + at(s, plan, x, w, z) + ")";
                }
            }
        }
        CityChecks.check(spills == 0, s.name + ": CITY-21 (11) no water let in beside the works (" + spills + (firstSpill.isEmpty() ? "" : ", first " + firstSpill) + ")");
        return "fill " + filled + ", cut " + cut + (lipsDams > 0 ? ", " + lipsDams + " water steps" : "");
    }

    /** The earthwork of the banks: blocks filled and cut. */
    static String summary(CityPlan plan) {
        long filled = 0, cut = 0;
        for (int[] r : plan.airportBanks.values()) {
            if (r[1] == CityEarthworks.CUT) cut += r[2] - r[0]; else filled += Math.max(0, r[0] - r[2]);
        }
        return "fill " + filled + ", cut " + cut;
    }

    /** The block after the plan: its write, else nature (solid to the ground, water to its surface). */
    static String at(CityChecks.Scene s, CityPlan plan, int x, int y, int z) {
        String id = plan.get(x, y, z);
        if (id != null) return id;
        int g = s.ground(x, z);
        if (y <= g) return "minecraft:stone";
        return s.wet(x, z) && y <= s.water(x, z) ? "minecraft:water" : CityPlan.AIR;
    }

    static boolean air(CityChecks.Scene s, CityPlan plan, int x, int y, int z) {
        String id = at(s, plan, x, y, z);
        return id.endsWith(":air") || id.contains("_door") || id.contains("carpet");
    }

    /** The highest water standing in the column after the plan (natural water the plan left), or MIN_VALUE. */
    static int waterTop(CityChecks.Scene s, CityPlan plan, int x, int z) {
        if (!s.wet(x, z)) return Integer.MIN_VALUE;
        for (int y = s.water(x, z); y > s.ground(x, z); y--) if (at(s, plan, x, y, z).endsWith("water")) return y;
        return Integer.MIN_VALUE;
    }

    /** CITY-24: the capital's square and {@code half} round its middle as "x y z state" lines, x and z from the square's middle. */
    static void square(CityChecks.Scene s, CityPlan plan, int half, File out) throws Exception {
        out.getParentFile().mkdirs();
        int cx = plan.squareX, cz = plan.squareZ;
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(out)), java.nio.charset.StandardCharsets.UTF_8)) {
            for (int x = cx - half; x <= cx + half; x++)
                for (int z = cz - half; z <= cz + half; z++) {
                    int g = s.ground(x, z), lo = Math.min(g, plan.squareLevel) - 3, hi = Math.max(g, plan.squareLevel) + 45;
                    for (int y = lo; y <= hi; y++) {
                        String id = at(s, plan, x, y, z);
                        if (id.endsWith(":air")) continue;
                        if (!id.endsWith("water") && y < g - 3 && plan.get(x, y, z) == null) continue;
                        if (id.equals("minecraft:stone") && plan.get(x, y, z) == null && y == g) id = y < 63 && s.wet(x, z) ? "minecraft:sand" : "minecraft:grass_block[snowy=false]";
                        else if (id.equals("minecraft:stone") && plan.get(x, y, z) == null && y > g - 3) id = "minecraft:dirt";
                        w.write((x - cx) + " " + y + " " + (z - cz) + " " + id + "\n");
                    }
                }
        }
    }

    /** The airport, its banks and the ground round them (60 out) as "x y z state" lines, x and z from the airport's middle. */
    static void dump(CityChecks.Scene s, CityPlan plan, File out) throws Exception {
        out.getParentFile().mkdirs();
        CityAirport ap = plan.airport;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int a : new int[]{0, CityAirport.LEN})
            for (int b : new int[]{0, CityAirport.COURT_B1}) {
                minX = Math.min(minX, ap.x(a, b)); maxX = Math.max(maxX, ap.x(a, b));
                minZ = Math.min(minZ, ap.z(a, b)); maxZ = Math.max(maxZ, ap.z(a, b));
            }
        int m = 60, ox = ap.x((int) CityAirport.AC, 60), oz = ap.z((int) CityAirport.AC, 60);
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(out)), java.nio.charset.StandardCharsets.UTF_8)) {
            for (int x = minX - m; x <= maxX + m; x++)
                for (int z = minZ - m; z <= maxZ + m; z++) {
                    int g = s.ground(x, z), lo = Math.min(g, ap.floor - 1) - 3, hi = Math.max(g, ap.floor + 26);   // a cut field below the ground too
                    int[] r = plan.airportBanks.get(CityPlan.cell(x, z));
                    if (r != null) lo = Math.min(lo, r[0] - 3);
                    for (int y = Math.max(lo, ap.floor - 80); y <= hi; y++) {
                        String id = at(s, plan, x, y, z);
                        if (id.endsWith(":air")) continue;
                        boolean hidden = !id.endsWith("water") && y < g - 3 && plan.get(x, y, z) == null;
                        if (hidden) continue;
                        if (id.equals("minecraft:stone") && plan.get(x, y, z) == null && y == g) id = y < 63 && s.wet(x, z) ? "minecraft:sand" : "minecraft:grass_block[snowy=false]";
                        else if (id.equals("minecraft:stone") && plan.get(x, y, z) == null && y > g - 3) id = "minecraft:dirt";
                        w.write((x - ox) + " " + y + " " + (z - oz) + " " + id + "\n");
                    }
                }
        }
    }
}
