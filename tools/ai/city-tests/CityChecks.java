import com.yourname.radaraddon.campaign.city.*;

import java.io.File;
import java.util.*;

/**
 * CITY-1 offline gates on synthetic terrain (plain, hill, coast, river valley): connected streets, tank grade and width, nothing
 * built on a carriageway, every door on a street, nothing in the water, inside the city, bounded foundations, deterministic plans.
 * Mutations must each break a gate. Usage: java CityChecks <previewDir> [--no-preview] [--mutation N]
 */
public final class CityChecks {
    static int checks, failed;
    /** Test-only: siting ignores the no-go discs. */
    static final int MUT_SITE_IGNORE_AVOID = 101;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; failures.add(what); System.out.println("  FAIL " + what); }
    }

    /** A synthetic terrain: ground function, water level where ground < sea (or a river band). */
    static final class Scene implements CityTerrain {
        final String name;
        final int cx, cz;
        final double entry;
        final java.util.function.IntBinaryOperator ground;
        final java.util.function.BiPredicate<Integer, Integer> river;
        /** CITY-8: real terrain (vanilla 1.20.1 generator, tools/ai/city-tests/terrain): the water surface per column. */
        java.util.function.IntBinaryOperator waterF;

        Scene(String name, int cx, int cz, double entry, java.util.function.IntBinaryOperator ground, java.util.function.BiPredicate<Integer, Integer> river) {
            this.name = name; this.cx = cx; this.cz = cz; this.entry = entry; this.ground = ground; this.river = river;
        }

        public int ground(int x, int z) { return ground.applyAsInt(x, z); }
        public int water(int x, int z) { if (waterF != null) return waterF.applyAsInt(x, z); int g = ground(x, z); if (river != null && river.test(x, z)) return g + 2; return g < 63 ? 63 : Integer.MIN_VALUE; }
        public int seaLevel() { return 63; }
    }

    static double noise(int x, int z, double scale, long seed) {
        double fx = x / scale, fz = z / scale;
        int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
        double tx = fx - x0, tz = fz - z0;
        tx = tx * tx * (3 - 2 * tx); tz = tz * tz * (3 - 2 * tz);
        double a = lat(x0, z0, seed), b = lat(x0 + 1, z0, seed), c = lat(x0, z0 + 1, seed), d = lat(x0 + 1, z0 + 1, seed);
        return (a + (b - a) * tx) * (1 - tz) + (c + (d - c) * tx) * tz;
    }

    static double lat(int x, int z, long seed) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ seed;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xffff) / 65535.0;
    }

    /**
     * CITY-8: a site of real 1.20.1 terrain (CityTerrainDump: vanilla noise generator, seed 12345) - winding rivers, puddles,
     * hills - with the entry from the first dry point on the rim (west, east, north, south, then the diagonals).
     */
    static Scene real(String file) {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(new java.io.FileInputStream(new File("tools/ai/city-tests/terrain", file)))))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            int x0 = in.readInt(), z0 = in.readInt(), n = in.readInt(), sea = in.readInt();
            short[] g = new short[n * n], w = new short[n * n];
            for (int i = 0; i < g.length; i++) g[i] = in.readShort();
            for (int i = 0; i < w.length; i++) w[i] = in.readShort();
            int cx = x0 + n / 2, cz = z0 + n / 2;
            java.util.function.IntBinaryOperator ground = (x, z) -> g[Math.max(0, Math.min(n - 1, x - x0)) * n + Math.max(0, Math.min(n - 1, z - z0))];
            java.util.function.IntBinaryOperator water = (x, z) -> { short v = w[Math.max(0, Math.min(n - 1, x - x0)) * n + Math.max(0, Math.min(n - 1, z - z0))]; return v == Short.MIN_VALUE ? Integer.MIN_VALUE : v; };
            double entry = Math.PI;
            for (double a : new double[]{Math.PI, 0, -Math.PI / 2, Math.PI / 2, 3 * Math.PI / 4, -3 * Math.PI / 4, Math.PI / 4, -Math.PI / 4}) {
                int ex = (int) Math.round(cx + Math.cos(a) * (n / 2 - 34)), ez = (int) Math.round(cz + Math.sin(a) * (n / 2 - 34));
                if (water.applyAsInt(ex, ez) <= ground.applyAsInt(ex, ez) && ground.applyAsInt(ex, ez) >= sea) { entry = a; break; }
            }
            Scene s = new Scene(file.replace(".bin.gz", ""), cx, cz, entry, ground, null);
            s.waterF = water;
            return s;
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    static List<Scene> scenes() {
        List<Scene> out = new ArrayList<>();

        out.add(new Scene("plain", 512, 512, Math.PI, (x, z) -> 70 + (int) Math.round(3 * noise(x, z, 24, 1)), null));
        out.add(new Scene("hill", 512, 512, Math.PI / 2, (x, z) -> 66 + (int) Math.round(30 * Math.exp(-Math.pow(Math.hypot(x - 545, z - 495) / 60.0, 2)) + 2 * noise(x, z, 16, 2)), null));
        out.add(new Scene("coast", 512, 512, Math.PI, (x, z) -> { double shore = 575 + 10 * Math.sin(z / 20.0); return x > shore ? 50 : 70 + (int) Math.round(2 * noise(x, z, 20, 3)) + (x > shore - 8 ? -4 : 0); }, null));
        // CITY-8 (user 11-03 "沿河城市"): a 25-wide river across the town south of the centre, banks 4-6 above the water
        out.add(new Scene("riverside", 512, 512, -Math.PI / 2, (x, z) -> Math.abs(z - 547) <= 12 ? 61 : 67 + (int) Math.round(2 * noise(x, z, 22, 5)), (x, z) -> Math.abs(z - 547) <= 12));
        for (String f : new String[]{"mc-river.bin.gz", "mc-river-hills.bin.gz", "mc-coast.bin.gz", "mc-hills.bin.gz"}) out.add(real(f));
        out.add(new Scene("valley", 512, 512, -Math.PI / 2, (x, z) -> 68 + (int) Math.round(Math.min(10, Math.abs(z - 560) / 6.0) + 2 * noise(x, z, 18, 4)), (x, z) -> Math.abs(z - 560) <= 5));
        // CITY-21 (user 11-04 "太小了 可能跑道就要300格 40宽"): the capital, radius 230, on rolling ground (its airport graded flat)
        out.add(new Scene("capital", 512, 512, Math.PI, (x, z) -> 70 + (int) Math.round(4 * noise(x, z, 40, 6) + 2 * noise(x, z, 14, 7)), null));
        // CITY-27 (user 11-05 "识别这个海湾或者说入海口水体来建造大型港口"): a bay east of the centre (an ellipse 110 x 96, its mouth 40
        // wide opening on the sea beyond the town), and a river meeting the sea inside the town
        out.add(new Scene("bay", 512, 512, Math.PI, (x, z) -> {
            boolean bay = Math.pow((x - 600) / 55.0, 2) + Math.pow((z - 512) / 48.0, 2) < 1, mouth = x >= 640 && Math.abs(z - 512) < 20, sea = x > 668 + 6 * Math.sin(z / 30.0);
            return bay || mouth || sea ? 46 : 68 + (int) Math.round(3 * noise(x, z, 22, 11));
        }, null));
        // (on a site of its own, 1024 south: on the coast scene's site it took its name)
        out.add(new Scene("estuary", 512, 1536, Math.PI, (x, z0) -> {
            int z = z0 - 1024;
            if (x > 594 + 8 * Math.sin(z / 25.0)) return 46;
            if (Math.abs(z - 566 - 6 * Math.sin(x / 30.0)) <= 11) return 61;
            return 67 + (int) Math.round(3 * noise(x, z, 22, 12));
        }, (x, z0) -> { int z = z0 - 1024; return x <= 594 + 8 * Math.sin(z / 25.0) && Math.abs(z - 566 - 6 * Math.sin(x / 30.0)) <= 11; }));
        return out;
    }

    static boolean airOrNull(String s) {
        return s == null || s.equals(CityPlan.AIR);
    }

    /** CITY-11: the province each scene's town lies in (as a campaign zone gives it), and the kind of town its ground makes. */
    static final java.util.Map<String, Integer> PROVINCE = java.util.Map.ofEntries(java.util.Map.entry("plain", 0), java.util.Map.entry("hill", 1), java.util.Map.entry("coast", 2), java.util.Map.entry("riverside", 0), java.util.Map.entry("mc-river", 1),
            java.util.Map.entry("mc-river-hills", 2), java.util.Map.entry("mc-coast", 0), java.util.Map.entry("mc-hills", 1), java.util.Map.entry("valley", 3), java.util.Map.entry("capital", 0), java.util.Map.entry("bay", 1), java.util.Map.entry("estuary", 2));
    static final java.util.Map<String, String> KIND = java.util.Map.ofEntries(java.util.Map.entry("plain", "market"), java.util.Map.entry("hill", "fortress"), java.util.Map.entry("coast", "market"), java.util.Map.entry("riverside", "trade"),
            java.util.Map.entry("mc-river", "trade"), java.util.Map.entry("mc-river-hills", "trade"), java.util.Map.entry("mc-coast", "market"), java.util.Map.entry("mc-hills", "fortress"), java.util.Map.entry("valley", "industry"), java.util.Map.entry("capital", "market"),
            java.util.Map.entry("bay", "market"), java.util.Map.entry("estuary", "market"));
    /** CITY-14 (user 11-03 "那就默认每个城都有个港口就行"): the towns on the sea - a harbour and a lighthouse besides their kind's works. */
    static final java.util.Set<String> SEA = java.util.Set.of("coast", "mc-coast", "mc-hills", "bay", "estuary");   // CITY-16: mc-hills at radius 174 reaches the coast

    /** The towns' seed (dev: CITY_SEED gives another town on the same site). */
    static final long SEED = System.getenv("CITY_SEED") != null ? Long.parseLong(System.getenv("CITY_SEED")) : 1234;
    /** A scene's town's seed: the capital its own (as zone 0 has in the campaign, so it is not the plain town's twin), the rest SEED. */
    /**
     * CITY-46: CITY_VERSION=N plans every scene as planner version N laid it (0: the current). A rule the current geometry makes
     * hold by itself is checked where it still decides: v51's blocks are as wide as the department store, flanked by side streets
     * on both hands, so its corner rule (mutation 62) is caught on the v50 capital.
     */
    static final int PLAN_VERSION = Integer.parseInt(System.getenv().getOrDefault("CITY_VERSION", "0"));

    static long seedOf(String scene) {
        return scene.equals("capital") ? SEED ^ 0xC17L : SEED;
    }
    /** CITY-9: the scenes with a windmill, a water tower. */
    static final java.util.Set<String> mills = new java.util.TreeSet<>(), towers = new java.util.TreeSet<>();
    /** CITY-12: the landmark designs and main street tree kinds seen across the scenes; each scene's skyline. */
    static final java.util.Set<String> towerDesigns = new java.util.TreeSet<>(), lightDesigns = new java.util.TreeSet<>(), millDesigns = new java.util.TreeSet<>(), waterDesigns = new java.util.TreeSet<>(), treeKinds = new java.util.TreeSet<>();
    /** CITY-11: each scene's town name; each province's style (the town's colours: walls, roofs, stone trim, road, square). */
    static final java.util.Map<String, String> names = new java.util.TreeMap<>(), styles = new java.util.TreeMap<>();

    static void run(CityParams p, File previews) throws Exception {
        siting(p, p.mutation == MUT_SITE_IGNORE_AVOID);
        capitalSiting(p);
        CityTownSpawnChecks.walk(p);                 // CITY-31
        cityThree(p);
        mills.clear();
        towers.clear();
        names.clear();
        styles.clear();
        CityStyleChecks.SEEN.clear();
        CitySiteChecks.reset();                      // CITY-37
        for (java.util.Set<String> c : java.util.List.of(towerDesigns, lightDesigns, millDesigns, waterDesigns, treeKinds)) c.clear();
        for (Scene s0 : scenes()) {
            Scene s = s0;
            if (System.getenv("CITY_ONLY") != null && !java.util.Arrays.asList(System.getenv("CITY_ONLY").split(",")).contains(s.name)) continue;   // dev: some scenes only
            // CITY-8 (user 11-03 "海岸城和山地城太小了"): real sites get their own radius, as the campaign sites them (CitySiting.radius)
            CityParams sp = p.copy();
            if (s.name.startsWith("mc-")) sp.radius = CitySiting.radius(s, s.cx, s.cz, p.radius);
            sp.province = PROVINCE.getOrDefault(s.name, -1);   // CITY-11: every province and every kind of town among the scenes
            if (s.name.equals("capital")) { sp.radius = CityParams.CAPITAL_RADIUS; sp.capital = true; }   // CITY-21
            sp.climate = CityNature.climate(s.name);          // CITY-36: by the scene's name (temperate but for mc-desert and the like)
            if (PLAN_VERSION > 0) CityPlanner.forVersion(sp, PLAN_VERSION);   // CITY-46: the scenes as an older planner laid them
            long t0 = System.nanoTime();
            CityPlan plan = CityPlanner.plan(s, sp, s.cx, s.cz, s.entry, seedOf(s.name));
            long ms = (System.nanoTime() - t0) / 1_000_000;
            gates(s, sp, plan);
            System.out.printf("%-8s radius %3d streets %2d houses %3d blocks %7d street cells %6d  %d ms  %s%n", s.name, sp.radius, plan.streets.size(), plan.houses.size(), plan.size(), plan.street.size(), ms, String.join("; ", plan.log));
            if (previews != null) CityPreview.render(s, plan, new File(previews, "city1-" + s.name));
        }
        if (CitySiteChecks.scenes >= 12) CitySiteChecks.across();   // CITY-37: over every scene
        CityGapChecks.run(p);                        // CITY-39: the ravine town, the bay capital
        if (System.getenv("CITY_ONLY") != null) return;
        // CITY-9 landmarks on round plans, and towns of their own character: the same river site with two seeds differs
        check(mills.size() >= 2 && towers.size() >= 1, "CITY-9 a windmill in 2+ scenes " + mills + ", a water tower in 1+ " + towers);
        Scene rs = null;
        for (Scene s0 : scenes()) if (s0.name.equals("mc-river")) rs = s0;
        CityParams rp = p.copy();
        rp.radius = CitySiting.radius(rs, rs.cx, rs.cz, p.radius);
        String c1 = CityPlanner.plan(rs, rp, rs.cx, rs.cz, rs.entry, 1234).character, c2 = CityPlanner.plan(rs, rp, rs.cx, rs.cz, rs.entry, 98765).character;
        System.out.println("  mc-river character with seed 1234: " + c1 + ", with seed 98765: " + c2);
        check(!c1.equals(c2), "CITY-9 a town's character follows its seed (mc-river: '" + c1 + "' vs '" + c2 + "')");
        // CITY-12 (user 11-03 "继续多样化升级"): the skylines differ - town towers of 3 and more designs among the scenes, lighthouses,
        // mills and water towers of 2 and more, street trees of 3 and more kinds; and the same river site with another seed
        System.out.println("  skylines: towers " + towerDesigns + ", lighthouses " + lightDesigns + ", mills " + millDesigns + ", water towers " + waterDesigns + ", street trees " + treeKinds);
        check(towerDesigns.size() >= 3 && lightDesigns.size() >= 2 && millDesigns.size() >= 2 && waterDesigns.size() >= 2 && treeKinds.size() >= 3, "CITY-12 skylines of many designs: towers " + towerDesigns.size() + " (>= 3), lighthouses " + lightDesigns.size() + " (>= 2), mills " + millDesigns.size() + " (>= 2), water towers " + waterDesigns.size() + " (>= 2), street trees " + treeKinds.size() + " (>= 3)");
        String k1 = CityPlanner.plan(rs, rp, rs.cx, rs.cz, rs.entry, 1234).skyline, k2 = CityPlanner.plan(rs, rp, rs.cx, rs.cz, rs.entry, 98765).skyline;
        System.out.println("  mc-river skyline with seed 1234: " + k1 + "; with seed 98765: " + k2);
        check(!k1.equals(k2), "CITY-12 a town's skyline follows its seed too (mc-river: '" + k1 + "' vs '" + k2 + "')");
        // CITY-11: every town its own name; the provinces their own styles (the synthetic scenes share one seed, so only the
        // province tells their colours apart)
        CityStyleChecks.across();                    // CITY-30
        System.out.println("  town names " + names + "; province styles " + styles);
        check(names.size() == new java.util.HashSet<>(names.values()).size() && !names.containsValue(""), "CITY-11 every town its own name " + names);
        check(new java.util.HashSet<>(styles.values()).size() >= 3, "CITY-11 the provinces' towns differ in style: " + new java.util.HashSet<>(styles.values()).size() + " styles among " + styles.size() + " provinces (>= 3)");
        // CITY-10: a grid town too - its walls, roofs, road and square follow its seed
        Scene ps = scenes().get(0);
        String g1 = CityPlanner.plan(ps, p, ps.cx, ps.cz, ps.entry, 1234).character, g2 = CityPlanner.plan(ps, p, ps.cx, ps.cz, ps.entry, 98765).character;
        String t1 = g1.substring(g1.indexOf('|')), t2 = g2.substring(g2.indexOf('|'));
        System.out.println("  plain colours with seed 1234: " + t1 + ", with seed 98765: " + t2);
        check(!t1.equals(t2), "CITY-10 a grid town's colours follow its seed (plain: '" + t1 + "' vs '" + t2 + "')");
    }

    /**
     * CITY-11 (user 11-03 "怎么让玩家更有探索的感觉 并且每个地点的城市有特色"): the town is the kind its ground makes, has a name, and
     * shows its kind from afar - a port its lighthouse, an industrial town its gasworks (and more factories), the others a town
     * tower with its spire, each 40 and more high; a fortress town its walls round it (half the ring and more, gates on its
     * streets, towers), a market town its group of mills.
     */
    static void identity(Scene s, Scene s0, CityParams p, CityPlan plan, java.util.Map<String, Integer> kinds) {
        String n = s.name, want = KIND.get(n);
        names.put(n, plan.name);
        int prov = PROVINCE.getOrDefault(n, -1);
        if (!n.startsWith("mc-") && prov >= 0) styles.put(CityIdentity.PROVINCES[prov], plan.character.substring(plan.character.indexOf('|')));
        String sign = want.equals("industry") ? "angled:gasworks" : "angled:spire";
        int signH = 0, windmills = 0, lightH = 0;
        for (CityPlan.House hh : plan.houses) { if (hh.type.startsWith(sign)) signH = Math.max(signH, hh.height); if (hh.type.startsWith("angled:windmill")) windmills++; if (hh.type.startsWith("angled:lighthouse")) lightH = Math.max(lightH, hh.height); }
        // CITY-14: on the sea a port besides the kind - its lighthouse 40 and more (its harbour: the CITY-4 / CITY-8 gates)
        check(plan.seaPort == SEA.contains(n) && (!plan.seaPort || lightH >= 40), n + ": CITY-14 every town on the sea its port and lighthouse (sea " + plan.seaPort + ", lighthouse " + lightH + " high)");
        System.out.printf("  %s identity: %s, %s in %s; %s %d high; fort %d columns; windmills %d, factories %d%n", n, plan.name, plan.kind, plan.province, sign.substring(7), signH, plan.fort.size(), windmills, kinds.getOrDefault("industry", 0));
        check(want.equals(plan.kind) && !plan.name.isEmpty() && !plan.province.isEmpty(), n + ": CITY-11 a " + want + " town with a name and a province (" + plan.kind + " '" + plan.name + "' in " + plan.province + ")");
        // the game names a town whose plan is not in memory from its snapshot (CityPlanner.who): the same as the plan's
        String[] who = CityPlanner.who(s0, p, s.cx, s.cz, seedOf(n));   // CITY-26: from the snapshot as it lay (graded within, as the plan)
        check(who[0].equals(plan.name) && who[1].equals(plan.kind) && who[2].equals(plan.province) && !CityIdentity.zh(who[1], who[2]).isEmpty(), n + ": CITY-11 the town known without its plan: " + String.join(" ", who) + " / " + CityIdentity.zh(who[1], who[2]));
        check(signH >= 40, n + ": CITY-11 its " + sign.substring(7) + " shows from afar (" + signH + " high, >= 40)");
        if (want.equals("fortress")) fort(s, p, plan);
        else check(plan.fort.isEmpty(), n + ": CITY-11 a fort ruin only by a fortress town (" + plan.fort.size() + " columns)");
        if (want.equals("market")) check(windmills >= 3, n + ": CITY-11 a market town's group of windmills (" + windmills + ", >= 3)");
        if (want.equals("industry")) check(kinds.getOrDefault("industry", 0) >= 3, n + ": CITY-11 an industrial town's works: gasworks and factories " + kinds.getOrDefault("industry", 0) + " (>= 3)");
    }

    /**
     * CITY-11 round 2 (user 11-03 "这个要塞城最好不要把城围起来 在城外的山上或者高处有个要塞建筑（差不多就是18世纪的遗址之类的就可以了）"):
     * the town is not walled in (no masonry on a ring round it); the fort ruin stands out at the rim (its outer side within 8 of
     * the edge) on the high ground (its level at or over the 75th percentile of the ground along the edge, the outer 28), no street,
     * lot or house on its
     * ground or the open ground round it, a footpath to a street; a ruin: of its revetment's columns a quarter and more standing 5
     * and more over its level (7 whole), a tenth and more down to 1 or nothing; and a fort, not a redoubt: 40 and more across.
     * Its levels follow the ground (each column within 2 of it): not dug into the hill.
     */
    static void fort(Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        // the rim band the fort may stand in (CITY-16, radius 174 on mc-hills: the band runs up mountains too steep for any fort): its
        // allowed directions (60 off the entry, 40 off the far side) and ground no rougher than the fort's 24 over 24 blocks
        java.util.List<Integer> band = new java.util.ArrayList<>();
        for (int x = s.cx - p.radius; x <= s.cx + p.radius; x += 3)
            for (int z = s.cz - p.radius; z <= s.cz + p.radius; z += 3) {
                double d = Math.hypot(x - s.cx, z - s.cz), an = Math.atan2(z - s.cz, x - s.cx);
                if (d < p.radius - 28 || d > p.radius || s.wet(x, z)) continue;
                if (Math.abs(Math.IEEEremainder(an - s.entry, 2 * Math.PI)) < Math.toRadians(60) || Math.abs(Math.IEEEremainder(an - s.entry - Math.PI, 2 * Math.PI)) < Math.toRadians(40)) continue;
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int i = -12; i <= 12; i += 6) for (int j = -12; j <= 12; j += 6) { int g = s.ground(x + i, z + j); lo = Math.min(lo, g); hi = Math.max(hi, g); }
                if (hi - lo <= 24) band.add(s.ground(x, z));
            }
        java.util.Collections.sort(band);
        int p75 = band.isEmpty() ? 0 : band.get(band.size() * 3 / 4);
        int onIt = 0, ring = 0, whole = 0, broken = 0, revet = 0;
        for (long c : plan.fortZone) if (plan.street.containsKey(c) || plan.lots.contains(c)) onIt++;
        for (CityPlan.House hh : plan.houses) for (int x = hh.rect[0]; x <= hh.rect[2]; x++) for (int z = hh.rect[1]; z <= hh.rect[3]; z++) if (plan.fortZone.contains(CityPlan.cell(x, z)) && (hh.cells == null || hh.cells.contains(CityPlan.cell(x, z)))) onIt++;
        for (long c : plan.fort) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean edge = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!plan.fort.contains(CityPlan.cell(x + d[0], z + d[1]))) edge = true;
            if (!edge) continue;
            int lv = plan.fortLevel.getOrDefault(c, plan.fortFloor);
            String base = plan.get(x, lv + 1, z);
            if (base == null || !(base.contains("stone_brick") || base.contains("cobblestone") || base.contains("gravel") || airish(base))) continue;
            int top = 0;
            for (int y = lv + 1; y <= lv + 9; y++) { String b = plan.get(x, y, z); if (b != null && (b.contains("stone_bricks") || b.equals("minecraft:cobblestone"))) top = y - lv; }
            revet++;
            if (top >= 5) whole++;
            if (top <= 1) broken++;
        }
        // no masonry ring round the town any more (CITY-11 round 1 walled it in at R - 3)
        for (int k = 0; k < 360; k++) {
            int x = (int) Math.round(s.cx + Math.cos(Math.toRadians(k)) * (p.radius - 3)), z = (int) Math.round(s.cz + Math.sin(Math.toRadians(k)) * (p.radius - 3));
            if (plan.fortZone.contains(CityPlan.cell(x, z))) continue;
            for (int y = s.ground(x, z) + 1; y <= s.ground(x, z) + 7; y++) { String b = plan.get(x, y, z); if (b != null && b.contains("stone_brick") && !plan.lots.contains(CityPlan.cell(x, z))) { ring++; break; } }
        }
        double at = Math.hypot(plan.fortX - s.cx, plan.fortZ - s.cz) / p.radius, rim = 0;
        for (long c : plan.fort) rim = Math.max(rim, Math.hypot(CityPlan.cellX(c) - s.cx, CityPlan.cellZ(c) - s.cz));
        System.out.printf("  %s fort ruin at %.2fR (outer side " + (int) rim + "), level %d (edge band p75 %d), %d street/lot/house cells on its ground, path %d, revetment %d columns: %d standing, %d broken; ring masonry %d%n", n, at, plan.fortFloor, p75, onIt, plan.fortPath, revet, whole, broken, ring);
        check(!plan.fort.isEmpty() && rim >= p.radius - 8 && plan.fortFloor >= p75 && onIt == 0 && plan.fortPath > 0, n + ": CITY-11 the fort ruin out on the high ground at the rim, apart from the town (its outer side " + (int) rim + " out >= R - 8 = " + (p.radius - 8) + ", level " + plan.fortFloor + " >= edge p75 " + p75 + ", " + onIt + " town cells on its ground, path " + plan.fortPath + ")");
        int[] box = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (long c : plan.fort) { box[0] = Math.min(box[0], CityPlan.cellX(c)); box[1] = Math.max(box[1], CityPlan.cellX(c)); }
        int across = plan.fort.isEmpty() ? 0 : box[1] - box[0] + 1;
        check(across >= 40, n + ": CITY-11 the fort 40 and more across (" + across + "; user 11-03 '太小了点' at 33)");
        check(revet > 0 && whole * 4 >= revet && broken * 10 >= revet, n + ": CITY-11 a ruin: of " + revet + " revetment columns " + whole + " standing (>= 25%), " + broken + " broken down (>= 10%)");
        check(ring <= 20, n + ": CITY-11 the town not walled in (" + ring + " columns of masonry on the old ring)");
        // (user 11-03 "这里不就暴露出暴力挖掘嵌入山体的问题了吗") it follows the hill: nowhere on its ground is dug more than 4 into it
        int dug = 0, deepest = 0;
        for (long c : plan.fortZone) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), gr = s.ground(x, z);
            for (int y = gr - 12; y <= gr - 5; y++) if (CityPlan.AIR.equals(plan.get(x, y, z))) { dug++; deepest = Math.max(deepest, gr - y); break; }
        }
        System.out.printf("  %s fort: %d columns dug more than 4 into the ground (deepest %d), level differences %s%n", n, dug, deepest, levelSpread(s, plan));
        check(dug == 0, n + ": CITY-11 the fort on the hill's own slope, not dug into it (" + dug + " columns dug 5 and more, deepest " + deepest + ")");
    }

    /** Largest |level - ground| under the fort. */
    static int levelSpread(Scene s, CityPlan plan) {
        int m = 0;
        for (java.util.Map.Entry<Long, Integer> e : plan.fortLevel.entrySet()) m = Math.max(m, Math.abs(e.getValue() - s.ground(CityPlan.cellX(e.getKey()), CityPlan.cellZ(e.getKey()))));
        return m;
    }

    static boolean airish(String b) {
        return b.equals(CityPlan.AIR) || b.contains("slab") || b.contains("vine");
    }

    /**
     * CITY-12: the scene's landmark designs (house types "angled:spire.lantaarn" and so on) and its street trees: the town's main
     * kind (CityIdentity.TREES) standing in its streets (logs off the lots and off the fort's ground), 8 and more of them; a market
     * town's mills of 2 designs.
     */
    static void skyline(Scene s, CityPlan plan) {
        String n = s.name;
        java.util.Set<String> mill = new java.util.TreeSet<>();
        for (CityPlan.House hh : plan.houses) {
            String t = hh.type;
            if (t.startsWith("angled:spire.")) towerDesigns.add(t.substring(13));
            if (t.startsWith("angled:lighthouse.")) lightDesigns.add(t.substring(18));
            if (t.startsWith("angled:windmill.")) { millDesigns.add(t.substring(16)); mill.add(t.substring(16)); }
            if (t.startsWith("angled:watertower.")) waterDesigns.add(t.substring(18));
        }
        java.util.Map<String, Integer> trees = new java.util.TreeMap<>();
        plan.forEach((x, y, z, id) -> {
            long c = CityPlan.cell(x, z);
            if (id.endsWith("_log[axis=y]") && !plan.lots.contains(c) && !plan.fortZone.contains(c) && plan.get(x, y - 1, z) != null && !plan.get(x, y - 1, z).endsWith("_log[axis=y]")) trees.merge(id.substring(10, id.indexOf("_log")), 1, Integer::sum);
        });
        String main = plan.skyline.replaceAll(".*trees (\\w+)/.*", "$1"), log = new String[]{"oak", "dark_oak", "birch", "cherry"}[java.util.Arrays.asList(CityIdentity.TREES).indexOf(main)];
        int mainTrees = trees.getOrDefault(log, 0);
        if (mainTrees >= 8) treeKinds.add(main);
        System.out.printf("  %s skyline: %s; landmarks %s; trees standing %s%n", n, plan.skyline, plan.houses.stream().filter(h -> h.type.matches("angled:(spire|lighthouse|windmill|watertower|gasworks).*")).map(h -> h.type.substring(7)).collect(java.util.stream.Collectors.toList()), trees);
        check(mainTrees >= 8, n + ": CITY-12 its streets planted with its own kind of tree (" + main + ": " + mainTrees + " trees, >= 8)");
        // CITY-26 (in the game, user 11-05: a town tower with a slot down the whole of its wall, its floors open to the street): a
        // tower's shaft closed - from its middle (under its finial), 2 to 20 over its floor, the air inside does not reach out of it
        int towers = 0, open = 0;
        for (CityPlan.House hh : plan.houses) {
            if (!hh.type.startsWith("angled:spire.")) continue;
            towers++;
            int tx = Integer.MIN_VALUE, tz = 0;
            for (int x = hh.rect[0]; x <= hh.rect[2]; x++)
                for (int z = hh.rect[1]; z <= hh.rect[3]; z++)
                    for (int y = hh.floor; y <= hh.floor + hh.height + 3; y++) if ("minecraft:lightning_rod[facing=up]".equals(plan.get(x, y, z))) { tx = x; tz = z; }
            boolean out = tx == Integer.MIN_VALUE;
            for (int y = hh.floor + 2; y <= hh.floor + 20 && !out; y++) {        // over the door, under the belfry
                String b0 = plan.get(tx, y, tz);
                if (b0 != null && !b0.equals(CityPlan.AIR)) continue;            // a floor
                java.util.Set<Long> seen = new java.util.HashSet<>();
                java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
                q.add(CityPlan.cell(tx, tz)); seen.add(CityPlan.cell(tx, tz));
                while (!q.isEmpty() && !out) {
                    long c = q.poll();
                    int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                    if (x < hh.rect[0] || z < hh.rect[1] || x > hh.rect[2] || z > hh.rect[3]) { out = true; break; }
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        String b = plan.get(x + d[0], y, z + d[1]);
                        long m = CityPlan.cell(x + d[0], z + d[1]);
                        if ((b == null || b.equals(CityPlan.AIR)) && seen.add(m)) q.add(m);
                    }
                }
            }
            if (out) { open++; System.out.printf("  %s open tower %s door %d,%d facing %d%n", n, hh.type, hh.doorX, hh.doorZ, hh.facing); }
        }
        check(open == 0, n + ": CITY-26 a town tower's shaft closed, no slot in its wall (" + open + " of " + towers + " open)");
        if (KIND.get(n).equals("market")) check(mill.size() >= 2, n + ": CITY-12 a market town's mills of 2 designs and more (" + mill + ")");
    }

    /** Share of the cells just beyond each street's pavements (dry, inside the town, not another street) that are lots. */
    static double frontage(Scene s, CityParams p, CityPlan plan) {
        int built = 0, all = 0;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        // PL-016 S4a: an anti-aircraft position's ground (its pit and the apron kept clear round it, CityFlak) is not the town's to
        // build on, as the fort ruin's is not: left out of the frontage, like the haven and the fort
        java.util.Set<Long> pits = new java.util.HashSet<>();
        for (int[] f : plan.flak) {
            double r = (f[0] == 0 ? 6.5 : 5.0) + 4.5;
            for (int x = f[1] - 12; x <= f[1] + 12; x++) for (int z = f[2] - 12; z <= f[2] + 12; z++) if (Math.hypot(x - f[1], z - f[2]) <= r) pits.add(CityPlan.cell(x, z));
        }
        for (CityPlan.Street st : plan.streets) {
            if (plan.portStreets.contains(st)) continue;           // CITY-27: a port street's one side is its quay
            int b0 = built, a0 = all;
            // CITY-32: just beyond this street's own pavement (the main street's is wider)
            double off = (st.kind == 0 && !p.mut(CityParams.MUT_NARROW_MAIN) && !p.mut(CityParams.MUT_NARROW) ? Math.max(p.streetHalf, p.mainHalf) : p.streetHalf) + p.pavement + 1;
            for (int i = 6; i < st.n() - 6; i++)
                for (int side = -1; side <= 1; side += 2) {
                    int x = (int) Math.round(st.x[i] - st.dz[i] * side * off), z = (int) Math.round(st.z[i] + st.dx[i] * side * off);
                    long c = CityPlan.cell(x, z);
                    if (!seen.add(c) || plan.street.containsKey(c) || plan.haven.contains(c) || plan.fortZone.contains(c) || pits.contains(c) || s.wet(x, z) || Math.hypot(x - s.cx, z - s.cz) > p.radius - 4) continue;   // CITY-11: the fort ruin's ground is not the town's
                    all++;
                    if (plan.lots.contains(c)) built++;
                    if (System.getenv("CITY_FRONT") != null) {
                        int near = 0;
                        String kindB = "-";
                        if (!plan.lots.contains(c)) for (int k = 1; k <= 6 && near == 0; k++) { int qx = (int) Math.round(st.x[i] - st.dz[i] * side * (off + k)), qz = (int) Math.round(st.z[i] + st.dx[i] * side * (off + k)); if (plan.lots.contains(CityPlan.cell(qx, qz))) { near = k; for (CityPlan.House hh : plan.houses) if (qx >= hh.rect[0] && qx <= hh.rect[2] && qz >= hh.rect[1] && qz <= hh.rect[3] && (hh.cells == null || hh.cells.contains(CityPlan.cell(qx, qz)))) kindB = hh.cells != null ? "angled" : "compass"; } }
                        System.out.println("FRONTCELL " + (x - s.cx) + " " + (z - s.cz) + " " + (plan.lots.contains(c) ? 1 : 0) + " " + near + " " + s.ground(x, z) + " " + st.level[i] + " " + kindB + " " + plan.get(x, st.level[i], z) + "/" + plan.get(x, st.level[i] + 1, z) + " " + plan.street.containsKey(CityPlan.cell((int) Math.round(st.x[i] - st.dz[i] * side * (off - 1)), (int) Math.round(st.z[i] + st.dx[i] * side * (off - 1)))));
                    }
                }
            if (System.getenv("CITY_FRONT") != null) System.out.println("    street " + plan.streets.indexOf(st) + " from " + (int) (st.x[0] - s.cx) + "," + (int) (st.z[0] - s.cz) + " n " + st.n() + " frontage " + (built - b0) + "/" + (all - a0));
        }
        return all == 0 ? 0 : (double) built / all;
    }

    /**
     * CITY-10: {planted, all} of the free columns behind the houses (within 7 of a lot, 3 or more from a street, dry, inside):
     * planted where the plan puts a garden thing on it - a hedge, fence, tree, crop, flower, bush, shed, composter.
     */
    static int[] gardenShare(Scene s, CityParams p, CityPlan plan) {
        java.util.Map<Long, Integer> d = new java.util.HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        java.util.function.LongPredicate free = c -> { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); return !plan.lots.contains(c) && !plan.street.containsKey(c) && !plan.fortZone.contains(c) && !s.wet(x, z) && Math.hypot(x - s.cx, z - s.cz) <= p.radius - 2; };
        for (long c : plan.lots) { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + dd[0], z + dd[1]); if (free.test(m) && !d.containsKey(m)) { d.put(m, 1); q.add(m); } } }
        while (!q.isEmpty()) { long c = q.poll(); if (d.get(c) >= 7) continue; int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + dd[0], z + dd[1]); if (free.test(m) && !d.containsKey(m)) { d.put(m, d.get(c) + 1); q.add(m); } } }
        int all = 0, planted = 0;
        String[] marks = {"leaves", "fence", "farmland", "wheat", "carrots", "potatoes", "beetroots", "tulip", "poppy", "dandelion", "cornflower", "daisy", "berry", "spruce_planks", "composter", "barrel", "log"};
        for (long c : d.keySet()) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), gr = s.ground(x, z);
            boolean near = false;
            for (int i = -2; i <= 2 && !near; i++) for (int j = -2; j <= 2 && !near; j++) if (plan.street.containsKey(CityPlan.cell(x + i, z + j))) near = true;
            if (near) continue;
            all++;
            boolean hit = false;
            for (int y = gr - 8; y <= gr + 9 && !hit; y++) { String b = plan.get(x, y, z); if (b != null) for (String m : marks) if (b.contains(m)) { hit = true; break; } }
            if (hit) planted++;
        }
        return new int[]{planted, all};
    }

    /** {distinct designs, identical neighbour pairs, neighbour pairs, distinct heights, height max - min} of a town's houses. */
    static int[] diversity(CityPlan plan) {
        java.util.Map<Long, Integer> owner = new java.util.HashMap<>();
        java.util.List<CityPlan.House> hs = plan.houses;
        for (int k = 0; k < hs.size(); k++) {
            CityPlan.House h = hs.get(k);
            for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) { long c = CityPlan.cell(x, z); if (h.cells == null || h.cells.contains(c)) owner.put(c, k); }
        }
        java.util.Set<Long> pairs = new java.util.HashSet<>();
        int same = 0;
        for (java.util.Map.Entry<Long, Integer> e : owner.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            for (int[] d : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {2, 0}, {0, 2}, {-2, 0}, {0, -2}}) {   // touching or a gap of one
                Integer o = owner.get(CityPlan.cell(x + d[0], z + d[1]));
                if (o == null || o.equals(e.getValue())) continue;
                int a = Math.min(o, e.getValue()), b = Math.max(o, e.getValue());
                if (pairs.add((long) a * 100000 + b) && hs.get(a).type.equals(hs.get(b).type)) same++;
            }
        }
        java.util.Set<String> designs = new java.util.HashSet<>();
        java.util.Set<Integer> heights = new java.util.TreeSet<>();
        for (CityPlan.House h : hs) { designs.add(h.type); heights.add(h.height); }
        int spread = heights.isEmpty() ? 0 : ((java.util.TreeSet<Integer>) heights).last() - ((java.util.TreeSet<Integer>) heights).first();
        return new int[]{designs.size(), same, pairs.size(), heights.size(), spread};
    }

    /**
     * CITY-26: the scene as the town stands on it - its ground graded first (CityPlan.graded; the plan writes the grading's cut and
     * fill), its water as it lay - for the gates that read the ground under what is built.
     */
    static Scene graded(Scene s, CityPlan plan) {
        if (plan.graded == null) return s;
        CityGrading.Surface g = plan.graded;
        Scene v = new Scene(s.name, s.cx, s.cz, s.entry, (x, z) -> { int l = g.at(x, z); return l == Integer.MIN_VALUE ? s.ground(x, z) : l; }, null);
        v.waterF = s::water;
        return v;
    }

    static void gates(Scene s0, CityParams p, CityPlan plan) {
        Scene s = graded(s0, plan);
        String n = s.name;
        CityInteriorChecks.scene(n, plan);          // CITY-15: doors get through, stairs climb, turned houses have stairs and rooms
        CityJoinChecks.gates(s, p, plan);           // CITY-16: streets joined with slabs and paving, no earth faces, no door over a drop
        CityStationChecks.gates(s, p, plan);        // CITY-17: a railway station, whole, its line's way out clear
        CityAirportChecks.gates(s, p, plan);        // CITY-21: a market town's airport, its runway clear
        CitySquareChecks.gates(s, p, plan);         // CITY-24: the capital's round square, its landmark, avenues
        CityFlakChecks.gates(s, p, plan);           // CITY-25: the capital's anti-aircraft positions
        CityTerrainChecks.gates(s, s0, p, plan);    // CITY-26: no cliffs in the town, the water's shore walled and railed, no plants left in the air
        CityEdgeChecks.gates(s0, p, plan);          // CITY-34: the grade round what is built, the capital's outline no circle, tram spans held
        CityNatureChecks.gates(s0, p, plan);        // CITY-36: the land round the town as its biome has it
        CitySiteChecks.gates(s0, p, plan);          // CITY-37: the town's building sites
        CityTowerChecks.gates(s0, p, plan);         // CITY-38: the town's high buildings
        CityGapChecks.gates(s0, p, plan);           // CITY-39: no ground left far from every street
        CityBlockChecks.gates(s0, p, plan);         // CITY-40: the capital's street walls, its diagonal avenues
        CityYardChecks.gates(s0, p, plan);          // CITY-41: the yards' buildings: reached, lit, clear
        CityGrandChecks.gates(s0, p, plan);         // CITY-42: the big buildings: the department store on its corner, apart
        CityLightChecks.gates(s0, p, plan);         // CITY-43: the houses' lamps in the plan
        CityTankChecks.gates(s0, p, plan);          // CITY-46: the streets wide enough for a tank
        CityPortChecks.gates(s, p, plan);            // CITY-27: a bay's or an estuary's great port
        CityFreightChecks.gates(s, p, plan);         // CITY-28: the great port's freight line off the station
        CityStyleChecks.gates(s, p, plan);           // CITY-30: the town's style by its ground
        check(!plan.streets.isEmpty() && plan.houses.size() >= (n.equals("plain") ? 20 : 8), n + ": a town (streets " + plan.streets.size() + ", houses " + plan.houses.size() + ")");
        // CITY-4 density (integration review: "a one-street village, far from the Rotterdam prototype"): closed blocks, terraces
        if (n.equals("plain")) {
            int shared = 0;
            for (CityPlan.House a : plan.houses) for (CityPlan.House b : plan.houses) if (a != b && a.facing == b.facing && touch(a.rect, b.rect)) { shared++; break; }
            check(plan.houses.size() >= 60 && shared >= plan.houses.size() / 4, n + ": a dense town: 60+ houses, a quarter of them in terraces (" + plan.houses.size() + " houses, " + shared + " sharing a wall)");
        }
        if (plan.streets.isEmpty()) return;
        // CITY-7 (user 11-03 "不够像一个城市"): street walls - the frontage just beyond the pavements is built up, not gaps of grass
        double front = frontage(s, p, plan);
        System.out.printf("  %s frontage built %.0f%%%n", n, front * 100);
        // CITY-8: real terrain (rivers, hills, puddles) gets 45%. PL-016 S4a: every town's five gun positions reshuffle its lots (the
        // estuary 56% -> 55% to 48% by where they go, streets with no position on them losing as much as those with one): others 50%
        double needFront = n.equals("plain") ? 0.65 : n.startsWith("mc-") ? 0.45 : 0.50;
        check(front >= needFront, n + ": CITY-7 street walls: frontage built " + Math.round(front * 100) + "% (plain >= 65%, real terrain >= 45%, others >= 50%; winding streets gave 13-36%)");
        // CITY-9 (user 11-03 "继续升级 提高要求 需要更多多样化"): variety - designs, identical neighbours, heights
        int[] div = diversity(plan);
        System.out.printf("  %s variety: %d designs, %d of %d neighbour pairs identical, %d heights (spread %d), character %s%n", n, div[0], div[1], div[2], div[3], div[4], plan.character);
        boolean riverTown = plan.log.stream().anyMatch(l -> l.startsWith("river town"));
        check(div[1] * 20 <= div[2] && div[0] >= (riverTown ? 40 : 45), n + ": CITY-9 variety: identical neighbours " + div[1] + " of " + div[2] + " pairs (<= 5%), " + div[0] + " designs (" + (riverTown ? "river towns >= 40" : ">= 45") + ")");
        if (riverTown) {
            // the turned houses: gables and roofs, ground floors, palettes, storeys (name type.palette.roof.ground.lintel.bay.floors.wood)
            java.util.Set<String> roofs = new java.util.TreeSet<>(), grounds = new java.util.TreeSet<>(), pals = new java.util.TreeSet<>(), floors = new java.util.TreeSet<>();
            for (CityPlan.House hh : plan.houses) {
                if (!hh.type.startsWith("angled:")) continue;
                String[] f = hh.type.substring(7).split("\\.");
                if (f.length < 8) continue;
                pals.add(f[1]); roofs.add(f[2]); grounds.add(f[3]); floors.add(f[6]);
            }
            System.out.printf("  %s turned houses: roofs %s, ground floors %s, palettes %s, storeys %s%n", n, roofs, grounds, pals, floors);
            check(roofs.size() >= 6 && grounds.size() >= 3 && pals.size() >= 6 && floors.size() >= 4, n + ": CITY-9 turned houses of many kinds: " + roofs.size() + " gables/roofs (>= 6), " + grounds.size() + " ground floors (>= 3), " + pals.size() + " palettes (>= 6), " + floors.size() + " storey counts (>= 4)");
        }
        for (CityPlan.House hh : plan.houses) { if (hh.type.startsWith("angled:windmill")) mills.add(n); if (hh.type.startsWith("angled:watertower")) towers.add(n); }
        skyline(s, plan);
        // CITY-10 (user 11-03 "还需要"): facade colours (each house's commonest wall block) and planted back gardens
        java.util.Map<String, Integer> facades = new java.util.TreeMap<>();
        for (CityPlan.House hh : plan.houses) {
            java.util.Map<String, Integer> cnt = new java.util.HashMap<>();
            for (int x = hh.rect[0]; x <= hh.rect[2]; x++) for (int z = hh.rect[1]; z <= hh.rect[3]; z++) {
                if (hh.cells != null && !hh.cells.contains(CityPlan.cell(x, z))) continue;
                for (int y = hh.floor + 1; y <= hh.floor + 6; y++) {
                    String b = plan.get(x, y, z);
                    if (b == null || airOrNull(b) || b.contains("glass") || b.contains("door") || b.contains("planks") || b.contains("slab") || b.contains("stairs")) continue;
                    cnt.merge(b.replaceAll("\\[.*", ""), 1, Integer::sum);
                }
            }
            cnt.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(e -> facades.merge(e.getKey().replace("minecraft:", ""), 1, Integer::sum));
        }
        int[] garden = gardenShare(s, p, plan);
        System.out.printf("  %s facade colours %s; gardens %d of %d interior columns planted%n", n, facades, garden[0], garden[1]);
        check(facades.size() >= 6 && garden[0] * 10 >= garden[1] * 3, n + ": CITY-10 facade colours " + facades.size() + " (>= 6), back gardens planted " + garden[0] + " of " + garden[1] + " (>= 30%)");
        // CITY-7 landmarks and infrastructure (user 11-03 "没有地标建筑教堂 公园之类的 功能性建筑电车站 电车轨道 工厂", "路边和街角的小细节")
        java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
        for (CityPlan.House hh : plan.houses) kinds.merge(hh.type.startsWith("angled:") ? "angled" : CityTemplates.get(Integer.parseInt(hh.type.split(":")[1])).kind, 1, Integer::sum);   // CITY-8: houses turned to a street at an angle
        identity(s, s0, p, plan, kinds);
        int[] rails = {0}, furniture = {0};
        plan.forEach((x, y, z, id) -> { if (id.startsWith("minecraft:rail")) rails[0]++; if (!plan.lots.contains(CityPlan.cell(x, z)) && (id.equals("minecraft:mud_brick_wall") || id.startsWith("minecraft:red_concrete") || id.equals("minecraft:flowering_azalea") || id.startsWith("minecraft:spruce_stairs") || id.equals("minecraft:red_stained_glass") || id.matches("minecraft:(oak|dark_oak|birch|cherry)_log\\[axis=y\\]") || id.endsWith("_terracotta"))) furniture[0]++; });   // CITY-12: street trees of four kinds
        int landmarks = (kinds.containsKey("church") ? 1 : 0) + (kinds.containsKey("park") ? 1 : 0) + (kinds.containsKey("tram") ? 1 : 0) + (kinds.containsKey("industry") ? 1 : 0);
        System.out.printf("  %s landmarks %s, tram rails %d, street furniture %d%n", n, kinds, rails[0], furniture[0]);
        check(rails[0] >= 40 && landmarks >= (n.equals("plain") ? 4 : n.startsWith("mc-") ? 1 : 2) && furniture[0] >= 20, n + ": CITY-7 a city's landmarks and infrastructure: church, park, tram stops, factories (" + landmarks + " kinds" + (n.equals("plain") ? ", all four" : ", 2+") + "), tram rails " + rails[0] + " (>= 40), street furniture " + furniture[0] + " (>= 20)");
        // CITY-8 waterfronts (user 11-03 "还要做海滨城市和沿河城市"): a quay along the shore with barges; on a river a bridge and the
        // city going on over the far bank
        if (n.startsWith("mc-")) System.out.printf("  %s quay %d cells, barges %d, bridge %d, haven %d, lighthouses %d%n", n, plan.quay.size(), plan.barges, plan.bridge.size(), plan.haven.size(), plan.lighthouses);
        if (n.equals("coast") || n.equals("riverside")) {
            int farBank = 0;
            for (CityPlan.House hh : plan.houses) if (n.equals("riverside") && hh.doorZ > 547) farBank++;
            System.out.printf("  %s quay %d cells, barges %d, bridge %d cells over water, houses on the far bank %d, haven %d cells, lighthouses %d%n", n, plan.quay.size(), plan.barges, plan.bridge.size(), farBank, plan.haven.size(), plan.lighthouses);
            if (n.equals("coast")) check(plan.quay.size() >= 40 && plan.barges >= 1, n + ": CITY-8 a quay along the sea front with moored barges (quay " + plan.quay.size() + " cells, barges " + plan.barges + ")");
            else check(plan.quay.size() >= 60 && plan.barges >= 1 && plan.bridge.size() >= 100 && farBank >= 10, n + ": CITY-8 quays on both banks, barges, a bridge, the city over the river (quay " + plan.quay.size() + ", barges " + plan.barges + ", bridge " + plan.bridge.size() + " deck cells over water, " + farBank + " houses on the far bank)");
        }
        // connected: every street / square cell reached from the entry along steps of at most one block
        CityPlan.Street main = plan.streets.get(0);
        long start = CityPlan.cell((int) Math.round(main.x[0]), (int) Math.round(main.z[0]));
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        if (plan.street.containsKey(start)) { q.add(start); seen.add(start); }
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = plan.street.get(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                Integer ml = plan.street.get(m);
                if (ml != null && Math.abs(ml - lev) <= 1 && seen.add(m)) q.add(m);
            }
        }
        check(seen.size() == plan.street.size(), n + ": every street cell connected to the entry (" + seen.size() + "/" + plan.street.size() + ")");
        // grade: one block in four at most, never two at once
        int step = 0, window = 0;
        for (CityPlan.Street st : plan.streets)
            for (int i = 0; i + 1 < st.n(); i++) {
                step = Math.max(step, Math.abs(st.level[i + 1] - st.level[i]));
                if (i + 4 < st.n()) window = Math.max(window, Math.abs(st.level[i + 4] - st.level[i]));
            }
        check(step <= 1 && window <= 1, n + ": streets climb at most one block in four (largest step " + step + ", largest rise over 4 blocks " + window + ")");
        // width and headroom: a 9-wide carriageway, 5 clear above it
        int narrow = 0, blocked = 0, samples = 0;
        for (CityPlan.Street st : plan.streets)
            for (int i = 3; i < st.n() - 3; i++) {
                double nx = -st.dz[i], nz = st.dx[i];
                boolean inside = true;
                for (int l = -p.streetHalf; l <= p.streetHalf; l++) {
                    double x = st.x[i] + nx * l, z = st.z[i] + nz * l;   // CITY-34: within the capital's own edge (its bays inside the radius)
                    if (Math.hypot(x - s.cx, z - s.cz) > Math.min(p.radius, CityPlanner.edge(p, seedOf(s0.name), s.cx, s.cz, s0.entry, x, z)) - 1) inside = false;
                }
                if (!inside) continue;
                samples++;
                for (int l = -p.streetHalf; l <= p.streetHalf; l++) {
                    int x = (int) Math.round(st.x[i] + nx * l), z = (int) Math.round(st.z[i] + nz * l);
                    Integer lev = plan.streetLevel(x, z);
                    if (lev == null) {
                        if (System.getenv("CITY_DEBUG") != null) System.out.println("    narrow: street " + plan.streets.indexOf(st) + " kind " + st.kind + " at " + i + "/" + st.n() + " (" + (x - s.cx) + "," + (z - s.cz) + ") l " + l + " ground " + s.ground(x, z) + " wet " + s.wet(x, z) + " lot " + plan.lots.contains(CityPlan.cell(x, z)) + " haven " + plan.haven.contains(CityPlan.cell(x, z)));
                        narrow++;
                        break;
                    }
                }
            }
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int kind = plan.streetKind.get(e.getKey());
            if (kind == 1 || kind == 3) continue; // pavement: lamp posts stand there; pier deck: railings, crane
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            for (int y = lev + 1; y <= lev + 5; y++) {
                String b = plan.get(x, y, z);
                if (airOrNull(b) || (y == lev + 1 && (b.contains("_slab") || b.startsWith("minecraft:rail") || b.startsWith(CityStation.TRACK_BLOCK + "[")))) continue;   // CITY-7: tram rails lie in the street; CITY-28: the freight line's track crosses it (or runs along it) on its paving
                if (plan.rail.contains(e.getKey()) && (b.startsWith(CityStation.BUFFER_BLOCK + "[") || b.startsWith(CityStation.STATION_BLOCK + "["))) continue;   // CITY-28: the goods siding's buffer stop and station
                if (System.getenv("CITY_DEBUG") != null) System.out.println("    over carriageway: " + x + "," + y + "," + z + " " + b + " kind " + kind + " lev " + lev);
                blocked++;
                break;
            }
        }
        check(samples > 0 && narrow == 0, n + ": carriageways " + (2 * p.streetHalf + 1) + " wide everywhere (" + narrow + " narrow of " + samples + " samples)");
        // CITY-32 (user 11-09 "需要扩宽主街道 目前的主街道太窄了"): the main street's carriageway 2 * mainHalf + 1 wide (13), where
        // nothing older stood in its way (water, a square, a street laid before it at another level): most of its length
        int wide = 0, mainSamples = 0;
        for (CityPlan.Street st : plan.streets) {
            if (st.kind != 0) continue;
            for (int i = 3; i < st.n() - 3; i++) {
                double nx = -st.dz[i], nz = st.dx[i];
                boolean in = true;
                for (int l = -p.mainHalf; l <= p.mainHalf; l++) if (Math.hypot(st.x[i] + nx * l - s.cx, st.z[i] + nz * l - s.cz) > p.radius - 1) in = false;
                if (!in) continue;
                mainSamples++;
                boolean full = true;
                for (int l = -p.mainHalf; l <= p.mainHalf && full; l++) {
                    int x = (int) Math.round(st.x[i] + nx * l), z = (int) Math.round(st.z[i] + nz * l);
                    Integer kk = plan.streetKind.get(CityPlan.cell(x, z));
                    if (plan.streetLevel(x, z) == null || kk == null || kk == 1) full = false;   // carriageway, not pavement
                }
                if (full) wide++;
            }
        }
        check(mainSamples > 0 && wide >= 0.8 * mainSamples, n + ": CITY-32 the main street's carriageway " + (2 * p.mainHalf + 1) + " wide (" + wide + " of " + mainSamples + " samples, 80% at least)");
        check(blocked == 0, n + ": nothing built on a carriageway or the square within 5 blocks above it (" + blocked + " cells)");
        // doors on the street
        int badDoor = 0;
        for (CityPlan.House h : plan.houses) {
            Integer out = plan.streetLevel(h.outX, h.outZ);
            String door = plan.get(h.doorX, h.doorY, h.doorZ);
            if (out == null || Math.abs(out - (h.floor - 1)) > 1 || door == null || !door.contains("_door")) badDoor++;
        }
        check(badDoor == 0, n + ": every door opens onto a street at its level (" + badDoor + " of " + plan.houses.size() + " not)");
        // CITY-6: the sample board's buildings, turned with their lots: the street door faces the street; variety of types
        String[] dirs = {"north", "east", "south", "west"};
        int wrongWay = 0;
        java.util.Set<String> names = new java.util.HashSet<>();
        for (CityPlan.House h : plan.houses) {
            String door = plan.get(h.doorX, h.doorY, h.doorZ);
            if (door == null || !door.contains("facing=" + dirs[(h.facing + 2) % 4])) { wrongWay++; if (System.getenv("CITY_DEBUG") != null) System.out.println("    door: " + h.type + " facing " + h.facing + " at " + h.doorX + "," + h.doorY + "," + h.doorZ + " = " + door + " below " + plan.get(h.doorX, h.doorY - 1, h.doorZ) + " above " + plan.get(h.doorX, h.doorY + 1, h.doorZ) + " kind " + plan.streetKind.get(CityPlan.cell(h.doorX, h.doorZ)) + " lot " + plan.lots.contains(CityPlan.cell(h.doorX, h.doorZ)) + " rect " + java.util.Arrays.toString(h.rect) + " floor " + h.floor + " pond " + plan.ponds.contains(CityPlan.cell(h.doorX, h.doorZ)) + " bridge " + plan.bridge.contains(CityPlan.cell(h.doorX, h.doorZ))); }
            names.add(h.type.substring(h.type.lastIndexOf(':') + 1));
        }
        check(wrongWay == 0, n + ": CITY-6 every street door is turned to face the street (" + wrongWay + " of " + plan.houses.size() + " not)");
        check(names.size() >= 4, n + ": CITY-6 at least four of the sample board's building types (" + names + ")");
        // water, bounds, foundations
        int[] wet = {0}, out = {0};
        double limit = p.radius + p.blendRadius + 2;
        plan.forEach((x, y, z, id) -> {
            boolean nature = plan.nature.contains(CityPlan.cell(x, z));   // CITY-36: lily pads and weed are the water's own (CityNatureChecks)
            if (s.wet(x, z) && !nature && !plan.harbour.contains(CityPlan.cell(x, z)) && !plan.ponds.contains(CityPlan.cell(x, z))) { if (wet[0] < 6 && System.getenv("CITY_DEBUG") != null) System.out.println("    in water: " + x + "," + y + "," + z + " " + id + " water " + s.water(x, z) + " ground " + s.ground(x, z)); wet[0]++; }   // harbour works stand in the water; puddles are filled
            // CITY-34: the fringe's fields go on beyond the town, within CityFarms.OUT of its radius (the ground the town reads)
            double d = Math.hypot(x + 0.5 - s.cx, z + 0.5 - s.cz);
            if (plan.farm.contains(CityPlan.cell(x, z)) || nature ? d > p.radius + CityFarms.OUT + 1.5   // CITY-36: the land round it as far
                    : d > limit + 1.5 && d > limit + Math.max(0, CityPlanner.edge(p, seedOf(s0.name), s.cx, s.cz, s0.entry, x, z) - p.radius) + 1.5) out[0]++;   // CITY-35: past its own edge's crest by as much
        });
        check(wet[0] == 0, n + ": nothing written in the sea or a river but the harbour works (" + wet[0] + " blocks)");
        // CITY-8 (user 11-03 "房子生成在河面上 ... 建筑物在河两边 不阻塞河面"): no lot stands on open water (filled puddles aside)
        int onWater = 0;
        for (long c : plan.lots) if (s.wet(CityPlan.cellX(c), CityPlan.cellZ(c)) && !plan.ponds.contains(c)) onWater++;
        // and a "puddle" built over really is one: its water body (all of it) is small
        int pondBig = 0;
        java.util.Map<Long, Integer> compSize = new java.util.HashMap<>();
        for (long c0 : plan.ponds) {
            if (compSize.containsKey(c0)) { if (compSize.get(c0) > 64) pondBig++; continue; }
            java.util.List<Long> comp = new java.util.ArrayList<>();
            java.util.ArrayDeque<Long> pq = new java.util.ArrayDeque<>();
            java.util.Set<Long> pseen = new java.util.HashSet<>();
            pq.add(c0); pseen.add(c0);
            while (!pq.isEmpty() && comp.size() < 5000) {
                long c = pq.poll(); comp.add(c);
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + d[0], z + d[1]); if (!pseen.contains(m) && s.wet(x + d[0], z + d[1])) { pseen.add(m); pq.add(m); } }
            }
            for (long c : comp) compSize.put(c, comp.size());
            if (comp.size() > 64) { pondBig++; if (System.getenv("CITY_DEBUG") != null) System.out.println("    big 'puddle' at " + (CityPlan.cellX(c0) - s.cx) + "," + (CityPlan.cellZ(c0) - s.cz) + " body " + comp.size()); }
        }
        onWater += 0;
        check(pondBig == 0, n + ": CITY-8 only puddles are built over, never part of a river or the sea (" + pondBig + " 'puddle' columns in a big water body)");
        check(onWater == 0, n + ": CITY-8 no house on a river or the sea (" + onWater + " lot columns on open water)");
        // CITY-19 (user 11-04 "这土和草方块没清理掉"): nothing of the ground left or laid over a haven's dug water
        int earthy = 0;
        for (long c : plan.haven) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int y = s.seaLevel() - 6; y <= s.seaLevel() + 30; y++) {
                String b = plan.get(x, y, z);
                if (b != null && (b.startsWith("minecraft:dirt") || b.startsWith("minecraft:grass_block") || b.startsWith("minecraft:coarse_dirt"))) { earthy++; break; }
            }
        }
        check(earthy == 0, n + ": CITY-19 no earth over a haven's water (" + earthy + " of " + plan.haven.size() + " haven columns)");
        // CITY-4 harbour: on the coast a pier out over the water, a Create crane, a CBC coastal battery; every mod block has a stand-in
        if (n.equals("coast")) {
            int[] crane = {0}, cannon = {0};
            plan.forEach((x, y, z, id) -> { if (id.startsWith(CityBlocks.GIRDER)) crane[0]++; if (id.startsWith(CityBlocks.BARREL)) cannon[0]++; });
            check(plan.harbour.size() >= 40 && crane[0] > 0 && cannon[0] > 0, n + ": a harbour: a pier over the water, a crane, a coastal battery (" + plan.harbour.size() + " cells over water, crane " + crane[0] + ", barrels " + cannon[0] + ")");
            // CITY-20 (user 11-04 "希望港口能更大一点"): a big pier with a T-head (it was 5 wide and stopped at 22); a big haven
            int span = 0;
            for (long a : plan.pier) for (long b : plan.pier) span = Math.max(span, Math.max(Math.abs(CityPlan.cellX(a) - CityPlan.cellX(b)), Math.abs(CityPlan.cellZ(a) - CityPlan.cellZ(b))));
            check(plan.pier.size() >= PIER_MIN && span >= 20, n + ": CITY-20 a big pier, a T-head at its end (" + plan.pier.size() + " deck cells over the water, " + span + " across)");
            check(plan.haven.size() >= HAVEN_MIN, n + ": CITY-20 big havens (" + plan.haven.size() + " cells)");
            naval(s, plan);
        } else if (!SEA.contains(n)) check(plan.dock.isEmpty() && plan.breakwater.isEmpty(), n + ": no naval base away from the sea (dock " + plan.dock.size() + ", breakwater " + plan.breakwater.size() + ")");
        int noFallback = 0;
        for (String id : plan.palette) if (!id.startsWith("minecraft:") && !CityBlocks.fallback(id).startsWith("minecraft:")) noFallback++;
        check(noFallback == 0, n + ": every Create / CBC block has a vanilla stand-in (" + noFallback + " without)");
        check(out[0] == 0, n + ": everything inside the city (" + out[0] + " blocks beyond " + (int) limit + ", the fields and the nature round it beyond " + (p.radius + CityFarms.OUT) + ")");
        int deep = 0;
        for (CityPlan.House h : plan.houses)
            for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++)
                { if (h.cells != null && !h.cells.contains(CityPlan.cell(x, z))) continue;   // CITY-8: a turned house stands on its own columns only
                  int gr = plan.ponds.contains(CityPlan.cell(x, z)) ? Math.max(s.water(x, z), s.ground(x, z)) : s.ground(x, z);   // a filled puddle stands at its surface
                  if (h.floor - 1 - gr > p.maxFill || gr - (h.floor - 1) > p.maxCut) deep++; }
        check(deep == 0, n + ": foundations within " + p.maxFill + " fill / " + p.maxCut + " cut (" + deep + " columns)");
        // deterministic
        CityPlan again = CityPlanner.plan(s0, p, s.cx, s.cz, s.entry, seedOf(n));   // CITY-26: from the ground as it lay (it is graded again)
        check(hash(again) == hash(plan) && again.size() == plan.size(), n + ": the same seed gives the same town");
    }

    /**
     * CITY-5 naval base on the coast: a dry dock dug in dry land with its floor below the sea, sealed from it (no open path for
     * water from the sea into the basin below sea level); a slipway from the quay down into the water; a breakwater out in the
     * water standing above it; the quay reached by the street network (the connectivity gate covers its cells).
     */
    /** CITY-20: the coast scene's big pier and havens (measured 11-04 with the small port: pier 112, havens 800). */
    static final int PIER_MIN = 250, HAVEN_MIN = 1000;

    static void naval(Scene s, CityPlan plan) {
        int sea = s.seaLevel(), lev = plan.navalLevel;
        int dryDock = 0;
        for (long c : plan.dock) if (!s.wet(CityPlan.cellX(c), CityPlan.cellZ(c)) && s.ground(CityPlan.cellX(c), CityPlan.cellZ(c)) >= sea) dryDock++;
        check(plan.dock.size() >= 9 * 24 && dryDock == plan.dock.size() && plan.dockFloor < sea - 1, "coast: a dry dock dug in dry land, its floor below the sea (" + plan.dock.size() + " basin cells, " + dryDock + " on dry land, floor " + (plan.dockFloor - sea) + " from the sea)");
        // sealed: flood through every cell that is not solid (planned air, or untouched ground above the terrain) at or below the
        // water line (sea - 1), from the basin; reaching an open water column is a leak
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        for (long c : plan.dock) for (int y = plan.dockFloor; y < sea; y++) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!solid(s, plan, x, y, z) && seen.add(CityPlan.cell(x, z) * 512 + y)) q.add(new int[]{x, y, z});
        }
        int leak = 0, basinAir = seen.size();
        while (!q.isEmpty() && leak == 0 && seen.size() < 200_000) {
            int[] a = q.poll();
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}}) {
                int x = a[0] + d[0], y = a[1] + d[1], z = a[2] + d[2];
                if (y >= sea || solid(s, plan, x, y, z) || !seen.add(CityPlan.cell(x, z) * 512 + y)) continue;
                if ((s.wet(x, z) || s.ground(x, z) < sea) && y > s.ground(x, z)) { leak++; break; }
                q.add(new int[]{x, y, z});
            }
        }
        check(basinAir > 0 && leak == 0, "coast: the dry dock is sealed from the sea (" + basinAir + " open cells below the water line in the basin, " + (leak == 0 ? "no way in for the sea" : "the sea gets in") + ")");
        int slipLand = 0, slipWet = 0;
        for (long c : plan.slipway) { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); if (s.wet(x, z) || s.ground(x, z) < sea) slipWet++; else slipLand++; }
        check(slipLand >= 9 * 20 && slipWet >= 9, "coast: a slipway from the quay down into the water (" + slipLand + " cells on land, " + slipWet + " in the water)");
        int bw = 0;
        for (long c : plan.breakwater) { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); if ((s.wet(x, z) || s.ground(x, z) < sea) && !airOrNull(plan.get(x, sea + 1, z))) bw++; }
        check(bw >= 30 && bw == plan.breakwater.size(), "coast: a breakwater out in the water standing above it (" + bw + " of " + plan.breakwater.size() + " cells)");
        int quay = 0;
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) if (plan.streetKind.get(e.getKey()) == 3 && e.getValue() == lev && !s.wet(CityPlan.cellX(e.getKey()), CityPlan.cellZ(e.getKey()))) quay++;
        check(lev > sea && quay >= 150, "coast: the naval base quay is part of the street network (" + quay + " quay cells at " + (lev - sea) + " above the sea)");
        // CITY-19 (user 11-04 "参考二战珍珠港再来点建筑和设施"): the base's own buildings line its street
        Map<String, Integer> navy = new TreeMap<>();
        for (CityPlan.House hh : plan.houses) {
            if (hh.type.startsWith("angled:")) continue;
            CityTemplates.Template t = CityTemplates.get(Integer.parseInt(hh.type.split(":")[1]));
            if (t.kind.equals("navy")) navy.merge(t.name, 1, Integer::sum);
        }
        int ships = navy.values().stream().mapToInt(Integer::intValue).sum();
        check(ships >= 3 && navy.size() >= 3, "coast: CITY-19 the naval base street lined with its own buildings, three kinds at least (" + ships + " " + navy + ")");
        int pierWet = 0;
        for (long c : plan.navalPier) if (s.wet(CityPlan.cellX(c), CityPlan.cellZ(c)) || s.ground(CityPlan.cellX(c), CityPlan.cellZ(c)) < sea) pierWet++;
        check(pierWet >= 7 * 8 && plan.moorings.size() >= 25, "coast: CITY-20 the base's own pier out over the water and mooring quays in the roads (" + pierWet + " pier cells over the water, " + plan.moorings.size() + " mooring cells)");
    }

    /** Solid for water: a planned block other than air (fences, chains and the like do not stand below the water line here), or ground. */
    static boolean solid(Scene s, CityPlan plan, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b != null) return !b.equals(CityPlan.AIR);
        return y <= s.ground(x, z);
    }

    /**
     * CITY-2 siting on a 2400-block square zone: a rough west, a flat middle with a node in it, a flat coast in the east. The
     * site lies inside the inset border, outside the node's disc, on dry ground, prefers the flat coast, and is the same each time.
     * CITY-16: the coast abreast of the node (inside its disc) is perfectly level, so a site that ignores the disc lands in it at
     * any radius (with the radius at 120 the best of the slightly rough coast happened to lie clear of the disc anyway).
     */
    static void siting(CityParams p, boolean ignoreAvoid) {
        CityTerrain t = new CityTerrain() {
            public int ground(int x, int z) {
                if (x > 2000) return 50;                                                     // the sea
                if (x < 800) return 70 + (int) Math.round(18 * noise(x, z, 40, 9));          // rough hills
                if (x > 1700 && Math.abs(z - 1200) < 300) return 70;                         // level coast abreast of the node
                return 70 + (int) Math.round(2 * noise(x, z, 30, 9));                        // flat
            }
            public int water(int x, int z) { return ground(x, z) < 63 ? 63 : Integer.MIN_VALUE; }
            public int seaLevel() { return 63; }
        };
        double[] px = {0, 2400, 2400, 0}, pz = {0, 0, 2400, 2400};
        List<double[]> avoid = List.of(new double[]{1300, 1200, 600});
        int[] a = CitySiting.pick(t, px, pz, avoid, p.radius, 96, 77, ignoreAvoid), b = CitySiting.pick(t, px, pz, avoid, p.radius, 96, 77, ignoreAvoid);
        boolean ok = a != null;
        double border = ok ? Math.min(Math.min(a[0], 2400 - a[0]), Math.min(a[1], 2400 - a[1])) : 0;
        check(ok && border >= p.radius + CitySiting.BORDER && !t.wet(a[0], a[1]), "CITY-2 site inside the zone, inset, on dry ground (" + (ok ? a[0] + "," + a[1] : "none") + ")");
        check(ok && Math.hypot(a[0] - 1300, a[1] - 1200) >= 600 + p.radius, "CITY-2 site keeps clear of the node's disc (" + (ok ? (int) Math.hypot(a[0] - 1300, a[1] - 1200) : -1) + ")");
        check(ok && a[0] >= 800 && a[0] + p.radius + 60 > 2000 - 1, "CITY-2 site prefers the flat coast (x " + (ok ? a[0] : -1) + ")");
        check(ok && b != null && a[0] == b[0] && a[1] == b[1], "CITY-2 site is the same each time");
    }

    /**
     * CITY-21 §9-10 (user 11-04 "条件太苛刻了 你要么一个指令 然后就在四个控制区里面找哪里可以生成首都 或者 主动修改地形成复合要求的样子并适应
     * 地形"): the test command's capital search, CitySiting.capitalSite, on four zones 1600 square, the player at 800,800 in zone 0.
     * (a) The sea within 700 of the player, zone 1 not usable (a town there): the capital goes into zone 2 or 3 - not round the player,
     * on dry ground, inside the zone's inset border, its airport fitting. (b) Rolling hills (+-16) round the player: found round him,
     * its airport only on ground levelled harder than AIR_CUT / AIR_FILL.
     */
    static void capitalSiting(CityParams p0) {
        CityParams p = p0.copy();
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        double[][] zx = {{0, 1600, 1600, 0}, {1600, 3200, 3200, 1600}, {0, 1600, 1600, 0}, {1600, 3200, 3200, 1600}};
        double[][] zz = {{0, 0, 1600, 1600}, {0, 0, 1600, 1600}, {1600, 1600, 3200, 3200}, {1600, 1600, 3200, 3200}};
        List<List<double[]>> avoid = List.of(List.of(), List.of(), List.of(), List.of());
        CityTerrain sea = new CityTerrain() {
            public int ground(int x, int z) { return Math.hypot(x - 800, z - 800) < 700 ? 50 : 70 + (int) Math.round(2 * noise(x, z, 30, 9)); }
            public int water(int x, int z) { return ground(x, z) < 63 ? 63 : Integer.MIN_VALUE; }
            public int seaLevel() { return 63; }
        };
        int[] a = CitySiting.capitalSite(sea, p, 800, 800, 0, zx, zz, new boolean[]{true, false, true, true}, avoid, -1, new int[0], new CitySiting.CapitalSearch());
        boolean ok = a != null && a[6] == 0 && (a[3] == 2 || a[3] == 3) && !sea.wet(a[0], a[1]);
        if (ok) {
            double[] qx = zx[a[3]], qz = zz[a[3]];
            double border = Math.min(Math.min(a[0] - qx[0], qx[1] - a[0]), Math.min(a[1] - qz[0], qz[2] - a[1]));
            ok = border >= CityParams.CAPITAL_RADIUS + CitySiting.BORDER
                    && CityPlanner.airportSite(sea, p, a[0], a[1], Math.atan2(a[5], a[4]), k -> false, 1, true, Integer.MAX_VALUE, CityPlanner.AIR_CUT_MAX, CityPlanner.AIR_FILL_MAX) != null;
        }
        check(ok, "CITY-21 (10) the sea round the player: the capital in another usable zone, inset, dry, its airport fitting (" + (a == null ? "none" : "zone " + a[3] + " at " + a[0] + "," + a[1] + ", near " + a[6]) + ")");
        CityTerrain rolling = new CityTerrain() {
            public int ground(int x, int z) { return 80 + (int) Math.round(8 * (Math.sin(x / 37.0) + Math.cos(z / 41.0))); }
            public int water(int x, int z) { return Integer.MIN_VALUE; }
            public int seaLevel() { return 63; }
        };
        int[] b = CitySiting.capitalSite(rolling, p, 800, 800, 0, zx, zz, new boolean[]{true, true, true, true}, avoid, -1, new int[0], new CitySiting.CapitalSearch());
        boolean near = b != null && b[6] == 1, strict = false, harder = false;
        if (b != null) {
            double e = Math.atan2(b[5], b[4]);
            strict = CityPlanner.airportSite(rolling, p, b[0], b[1], e, k -> false, 1, false, Integer.MAX_VALUE, CityPlanner.AIR_CUT, CityPlanner.AIR_FILL) != null;
            harder = CityPlanner.airportSite(rolling, p, b[0], b[1], e, k -> false, 1, false, Integer.MAX_VALUE, CityPlanner.AIR_CUT_MAX, CityPlanner.AIR_FILL_MAX) != null;
        }
        check(near && !strict && harder, "CITY-21 (10) rolling hills round the player: the capital round him, its airport on ground levelled harder (" + (b == null ? "none" : b[0] + "," + b[1] + " near " + b[6] + ", strict " + strict + ", harder " + harder) + ")");
    }

    /**
     * CITY-3 planning on a snapshot: the main street starts where the road ends (outside the disc) at the road's level; columns the
     * virtual run found blocked get nothing; a snapshot plans the same town twice.
     */
    static void cityThree(CityParams p) {
        Scene s = scenes().get(0);
        CityHeights hts = new CityHeights(s.cx - CityHeights.span(p.radius) / 2, s.cz - CityHeights.span(p.radius) / 2, CityHeights.span(p.radius), 63);
        for (int x = hts.x0; x < hts.x0 + hts.size; x++) for (int z = hts.z0; z < hts.z0 + hts.size; z++) hts.set(x, z, s.ground(x, z), s.water(x, z));
        int rx = s.cx - p.radius - 6, rz = s.cz, ry = s.ground(rx, rz);
        CityPlan a = CityPlanner.plan(hts, p, s.cx, s.cz, rx, rz, ry, 99);
        boolean meets = !a.streets.isEmpty() && Math.hypot(a.streets.get(0).x[0] - rx, a.streets.get(0).z[0] - rz) < 1.5 && a.streets.get(0).level[0] == ry && a.streetLevel(rx, rz) != null && a.streetLevel(rx, rz) == ry;
        check(meets, "CITY-3 the main street starts where the road ends, at its level (" + (a.streets.isEmpty() ? "no street" : String.format("%.0f,%.0f lev %d", a.streets.get(0).x[0], a.streets.get(0).z[0], a.streets.get(0).level[0])) + " vs " + rx + "," + rz + " lev " + ry + ")");
        // someone's house on the main street half way in: its columns blocked, planned again
        CityPlan.Street m = a.streets.isEmpty() ? null : a.streets.get(0);
        if (m != null) {
            int hx = (int) Math.round(m.x[m.n() / 3]), hz = (int) Math.round(m.z[m.n() / 3]);
            for (int x = hx - 4; x <= hx + 4; x++) for (int z = hz - 4; z <= hz + 4; z++) hts.blocked.add(CityPlan.cell(x, z));
        }
        CityPlan b = CityPlanner.plan(hts, p, s.cx, s.cz, rx, rz, ry, 99);
        int[] onBlocked = {0};
        b.forEach((x, y, z, id) -> { if (hts.blocked(x, z)) onBlocked[0]++; });
        check(!b.streets.isEmpty() && onBlocked[0] == 0, "CITY-3 nothing planned on columns the virtual run found blocked (" + onBlocked[0] + " blocks)");
        CityPlan c = CityPlanner.plan(hts, p, s.cx, s.cz, rx, rz, ry, 99);
        check(hash(b) == hash(c), "CITY-3 a saved snapshot plans the same town again");
    }

    /** Two footprints side by side with no gap (a shared wall line). */
    static boolean touch(int[] a, int[] b) {
        boolean xTouch = (a[2] + 1 == b[0] || b[2] + 1 == a[0]) && a[1] <= b[3] && b[1] <= a[3];
        boolean zTouch = (a[3] + 1 == b[1] || b[3] + 1 == a[1]) && a[0] <= b[2] && b[0] <= a[2];
        return xTouch || zTouch;
    }

    static long hash(CityPlan plan) {
        long[] h = {1125899906842597L};
        plan.forEach((x, y, z, id) -> h[0] = h[0] * 31 + (((long) x * 73856093) ^ ((long) y * 19349663) ^ ((long) z * 83492791) ^ id.hashCode()));
        return h[0];
    }

    /** CITY-6: the exported Rotterdam templates (tools/ai/city_art_export.py) and the block-state turning. */
    static void templates() {
        List<CityTemplates.Template> all = CityTemplates.all();
        check(all.size() >= 100, "CITY-6 templates loaded (" + all.size() + ")");
        for (String k : new String[]{"main", "upper", "branch", "cliff", "harbour", "plaza"}) check(!CityTemplates.kind(k).isEmpty(), "CITY-6 templates for " + k + " streets (" + CityTemplates.kind(k).size() + ")");
        int badDoor = 0, beyond = 0, wide = 0;
        for (CityTemplates.Template t : all) {
            java.util.Map<Long, String> at = new java.util.HashMap<>();
            for (int i = 0; i < t.cells.length; i += 4) {
                int x = t.cells[i], y = t.cells[i + 1], z = t.cells[i + 2];
                at.put(((long) x << 40) ^ ((long) (y & 0xfffff) << 20) ^ (z & 0xfffff), CityTemplates.state(t.cells[i + 3]));
                if (z < -1) beyond++;
                if (t.terrace && (x < 0 || x >= t.w)) wide++;
            }
            String lo = at.get(((long) t.doorX << 40) ^ ((long) (t.doorY & 0xfffff) << 20) ^ (t.doorZ & 0xfffff));
            String up = at.get(((long) t.doorX << 40) ^ ((long) ((t.doorY + 1) & 0xfffff) << 20) ^ (t.doorZ & 0xfffff));
            if (lo == null || up == null || !lo.contains("_door[") || !lo.contains("half=lower") || !up.contains("half=upper")) badDoor++;
        }
        check(badDoor == 0, "CITY-6 every template has a two-high street door at its recorded spot (" + badDoor + " not)");
        CityInteriorChecks.templates();
        CityTowerChecks.templates();                 // CITY-38
        CityGrandChecks.templates();                 // CITY-42
        CityLightChecks.templates();                 // CITY-43
        check(beyond == 0, "CITY-6 nothing reaches past the pavement (" + beyond + " cells)");
        check(wide == 0, "CITY-6 terraced templates stay between their party walls (" + wide + " cells)");
        check(CityTemplates.turn("minecraft:oak_stairs[facing=north,half=bottom]", 1).equals("minecraft:oak_stairs[facing=east,half=bottom]")
                && CityTemplates.turn("minecraft:chain[axis=x]", 3).equals("minecraft:chain[axis=z]")
                && CityTemplates.turn("minecraft:rail[shape=north_south]", 1).equals("minecraft:rail[shape=east_west]")
                && CityTemplates.turn("minecraft:tripwire[east=true,west=true,north=false,south=false]", 1).equals("minecraft:tripwire[south=true,north=true,east=false,west=false]")
                && CityTemplates.turn("minecraft:white_banner[rotation=4]", 2).equals("minecraft:white_banner[rotation=12]")
                && CityTemplates.turn("minecraft:bricks", 3).equals("minecraft:bricks"), "CITY-6 block states turn with the lot (facing, axis, rail shape, connections, banner rotation)");
    }

    public static void main(String[] args) throws Exception {
        templates();
        File previews = args.length > 0 ? new File(args[0]) : null;
        boolean preview = true;
        int only = -1;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--no-preview")) preview = false;
            else if (args[i].equals("--mutation")) only = Integer.parseInt(args[++i]);
        }
        if (only >= 0) {
            CityParams p = new CityParams(); p.mutation = only;
            run(p, null);
            System.out.println((failed == 0 ? "PASS" : "FAIL") + " checks=" + checks + " failed=" + failed);
            System.exit(failed == 0 ? 0 : 1);
        }
        if (preview && previews != null) previews.mkdirs();
        run(new CityParams(), preview ? previews : null);
        int prodChecks = checks, prodFailed = failed;
        if (System.getenv("CITY_ONLY") != null) { System.out.println("production (some scenes): checks=" + checks + " failed=" + failed); System.exit(failed == 0 ? 0 : 1); }
        int[] muts = {CityParams.MUT_NO_GRADE, CityParams.MUT_NARROW, CityParams.MUT_DOOR_BACK, CityParams.MUT_OVERLAP, MUT_SITE_IGNORE_AVOID, CityParams.MUT_IGNORE_BLOCKED, CityParams.MUT_SPARSE, CityParams.MUT_NO_HARBOUR, CityParams.MUT_NO_NAVAL, CityParams.MUT_DOCK_OPEN, CityParams.MUT_NO_TURN, CityParams.MUT_NO_INFILL, CityParams.MUT_ORGANIC, CityParams.MUT_NO_LANDMARKS, CityParams.MUT_NO_WATERFRONT, CityParams.MUT_MONOTONE, CityParams.MUT_PLAIN_GROUNDS, CityParams.MUT_NO_IDENTITY, CityParams.MUT_ONE_SKYLINE, CityParams.MUT_CORNER_DOOR, CityParams.MUT_EMPTY_HOUSES, CityParams.MUT_ROUGH_JOINS, CityParams.MUT_NO_STATION, CityParams.MUT_NO_NAVY_YARD, CityParams.MUT_BLEND_HAVEN, CityParams.MUT_SMALL_PORT, CityParams.MUT_NO_AIRPORT, CityParams.MUT_BARE_AIRPORT, CityParams.MUT_NO_BANKS, CityParams.MUT_NO_ETOILE, CityParams.MUT_NO_FLAK, CityParams.MUT_NO_GRADING, CityParams.MUT_OPEN_SHORES, CityParams.MUT_LEAVE_PLANTS, CityParams.MUT_NO_GREAT_PORT, CityParams.MUT_NO_FREIGHT, CityParams.MUT_ONE_LEVEL_QUAY, CityParams.MUT_NO_MARINA, CityParams.MUT_NO_TERRAIN_STYLE, CityParams.MUT_TOWN_ANYWHERE, CityParams.MUT_FLAK_CAPITAL_ONLY, CityParams.MUT_MUZZLE_ON_BARREL, CityParams.MUT_NARROW_MAIN, CityParams.MUT_ROUND_EDGE, CityParams.MUT_ROUND_GRADE, CityParams.MUT_LOOSE_SPAN, CityParams.MUT_NO_FARMS};
        String[] names = {"no-grade", "narrow", "door-back", "overlap", "site-ignore-avoid", "ignore-blocked", "sparse", "no-harbour", "no-naval", "dock-open", "no-turn", "no-infill", "organic", "no-landmarks", "no-waterfront", "monotone", "plain-grounds", "no-identity", "one-skyline", "corner-door", "empty-houses", "rough-joins", "no-station", "no-navy-yard", "blend-haven", "small-port", "no-airport", "bare-airport", "no-banks", "no-etoile", "no-flak", "no-grading", "open-shores", "leave-plants", "no-great-port", "no-freight", "one-level-quay", "no-marina", "no-terrain-style", "town-anywhere", "flak-capital-only", "muzzle-on-barrel", "narrow-main", "round-edge", "round-grade", "loose-span", "no-farms"};
        int caught = 0;
        System.out.println("| mutation | result | first failure |");
        for (int m = 0; m < muts.length; m++) {
            int before = failed;
            List<String> f0 = new ArrayList<>(failures);
            CityParams p = new CityParams(); p.mutation = muts[m];
            java.io.PrintStream o = System.out;
            System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));
            run(p, null);
            System.setOut(o);
            boolean hit = failed > before;
            if (hit) caught++;
            String first = hit ? failures.get(f0.size()) : "";
            System.out.println("| " + names[m] + " | " + (hit ? "caught" : "MISSED") + " | " + first + " |");
            failures.subList(f0.size(), failures.size()).clear();
            failed = before;
        }
        System.out.println("production: checks=" + prodChecks + " failed=" + prodFailed);
        System.out.println("mutations caught: " + caught + "/" + muts.length);
        System.exit(prodFailed == 0 && caught == muts.length ? 0 : 1);
    }
}
