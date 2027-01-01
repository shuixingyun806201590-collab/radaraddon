package com.yourname.radaraddon.campaign.city;

import com.yourname.radaraddon.campaign.city.CityDistricts.District;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.LongPredicate;

import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailGeom;
import com.yourname.radaraddon.campaign.rail.RailParams;
import com.yourname.radaraddon.campaign.rail.RailPlanner;
import com.yourname.radaraddon.campaign.rail.RailTerrain;

/**
 * CITY-1 (PL-009): lays a town on real ground, deterministic for a terrain, centre, entry direction and seed. The main street comes
 * in where the road arrives, crosses the central square and goes on out; side streets grow off it following the lie of the land
 * (each step takes the heading that climbs least); every street is held to the tank grade, paved with kerbs and pavements, cut or
 * filled with masonry faces; lots along the streets face them, houses stand on levelled foundations with their door on the
 * pavement; the free ground round it all is sloped 1:1, a retaining wall where that would need too much. Ported from the
 * prototype's algorithms (profile, lay_street, grow_branch, footprint, foundation, blend) onto arbitrary terrain.
 */
public final class CityPlanner {
    private final CityTerrain t;
    private final CityParams p;
    private final CityPlan plan;
    private final Random rng;
    private final int cx, cz, sea;
    /** Ground height as cut and filled so far (cells not in it: the terrain's). */
    private final HeightEdits h;
    private HeightEdits streetLevels;
    /** Cells whose level is fixed (streets, plaza, foundations) and cells taken by a structure (streets, lots, walls). */
    private final Map<Long, Integer> fixed = new HashMap<>();
    private final CityCellSet taken = new CityCellSet();
    private final CityColumns lots = new CityColumns();
    private final CityRoadCells roadCells = new CityRoadCells();

    private final long seed;

    /** CITY-26: the ground is graded first ({@link #graded}): streets climb up to gradeStreet, free ground is sloped out to gradeBlend. */
    private final boolean gradedGround;
    /** The steepest a street climbs (blocks per block along it). */
    private final double grade;

    private CityPlanner(CityTerrain t, CityParams p, int cx, int cz, long seed) {
        if (p.mut(CityParams.MUT_NARROW_STREETS)) { p.streetHalf = 4; p.pavement = 1; p.mainHalf = 6; p.branchEvery = 40; }   // CITY-46: the streets as before
        this.gradedGround = !p.mut(CityParams.MUT_NO_GRADING) && p.gradeSlope > 0;
        this.grade = gradedGround ? Math.max(p.maxGrade, p.gradeStreet) : p.maxGrade;
        this.t = t;
        this.p = p.version >= 55 ? p.copy() : p;
        this.cx = cx;
        this.cz = cz;
        this.sea = t.seaLevel();
        this.h = new HeightEdits(cx, cz, p.radius);
        this.rng = new Random(seed);
        this.seed = seed;
        this.plan = new CityPlan(cx, cz, p.radius);
        // CITY-9: the town's own character, from its seed on a stream of its own (the street and lot draws stay as they were)
        this.drng = new Random(seed * 0x5DEECE66DL + 0x9E3779B9L);
        int n = CityAngled.PALETTES.length;
        palOrder = new int[n];
        for (int k = 0; k < n; k++) palOrder[k] = k;
        for (int k = n - 1; k > 0; k--) { int j = drng.nextInt(k + 1), t0 = palOrder[k]; palOrder[k] = palOrder[j]; palOrder[j] = t0; }
        // the 1930s white is a district's, never among a town's two main colours; the main colour mostly a brick (Rotterdam was brick)
        for (int k = 0; k < 2; k++) if (palOrder[k] == 7) { palOrder[k] = palOrder[n - 1]; palOrder[n - 1] = 7; }
        java.util.Set<Integer> brick = java.util.Set.of(0, 1, 2, 5, 8);
        if (!brick.contains(palOrder[0]) && drng.nextDouble() < 0.8)
            for (int k = 1; k < n; k++) if (brick.contains(palOrder[k])) { int t0 = palOrder[0]; palOrder[0] = palOrder[k]; palOrder[k] = t0; break; }
        favRoof = drng.nextInt(4);                                            // stepped, spout, neck or bell
        // CITY-10: the compass-lot houses' colours (their templates recoloured), the road's setts, the square's paving
        double a = drng.nextDouble(), b = drng.nextDouble();
        wallTown = a < 0.5 ? 0 : a < 0.75 ? 1 : 2;
        roofTown = b < 0.5 ? 0 : b < 0.75 ? 1 : b < 0.9 ? 2 : 3;
        if (wallTown == 1 && roofTown == 2) roofTown = 0;                    // no clinker under a clinker-red roof
        quartzTown = drng.nextBoolean();
        roadStyle = drng.nextInt(ROADS.length);
        squareStyle = drng.nextInt(SQUARES.length);
        // CITY-11: the province's style, most of the time (the towns of one part of the world look akin, each its own within it)
        province = CityIdentity.province(p, cx, cz);
        if (!p.mut(CityParams.MUT_NO_IDENTITY)) {
            int[] pp = CityIdentity.PALETTES[province];
            if (drng.nextDouble() < 0.75) { swapTo(0, pp[0]); swapTo(1, pp[1]); }
            if (drng.nextDouble() < 0.7) wallTown = CityIdentity.WALL[province];
            if (drng.nextDouble() < 0.7) roofTown = CityIdentity.ROOF[province];
            if (drng.nextDouble() < 0.7) quartzTown = CityIdentity.QUARTZ[province];
            if (drng.nextDouble() < 0.7) roadStyle = CityIdentity.ROAD[province];
            if (drng.nextDouble() < 0.7) favRoof = CityIdentity.GABLE[province];
            if (wallTown == 1 && roofTown == 2) roofTown = 0;
        }
        plan.province = CityIdentity.PROVINCES[province];
        plan.character = CityAngled.PALETTES[palOrder[0]][0] + "/" + CityAngled.PALETTES[palOrder[1]][0] + " " + CityAngled.ROOFS[favRoof]
                + " | walls " + WALLS[wallTown] + ", roofs " + ROOFS_T[roofTown] + ", trim " + (quartzTown ? "quartz" : "sandstone") + ", road " + ROADS[roadStyle] + ", square " + SQUARES[squareStyle];
        // CITY-12: the skyline's designs and the street trees, by the province and the seed (no draw on drng: colours unchanged)
        boolean one = p.mut(CityParams.MUT_ONE_SKYLINE);
        towerDesign = one ? 0 : CityIdentity.pick(CityIdentity.TOWER, province, seed, 0);
        lightDesign = one ? 0 : CityIdentity.pick(CityIdentity.LIGHT, province, seed, 1);
        millFirst = one ? 0 : CityIdentity.pick(CityIdentity.MILL, province, seed, 2);
        millSecond = one ? 0 : CityIdentity.MILL[province][CityIdentity.MILL[province][0] == millFirst ? 1 : 0];
        waterDesign = one ? 0 : CityIdentity.pick(CityIdentity.WATER, province, seed, 3);
        treeMain = one ? CityIdentity.LINDE : CityIdentity.pick(CityIdentity.TREE, province, seed, 4);
        treeSecond = one ? CityIdentity.LINDE : CityIdentity.TREE[province][CityIdentity.TREE[province][0] == treeMain ? 1 : 0];
        plan.skyline = "tower " + CityLandmarks.TOWERS[towerDesign] + ", lighthouse " + CityLandmarks.LIGHTS[lightDesign] + ", mills " + CityAngled.MILLS[millFirst] + "/" + CityAngled.MILLS[millSecond]
                + ", water tower " + CityAngled.WATERS[waterDesign] + ", trees " + CityIdentity.TREES[treeMain] + "/" + CityIdentity.TREES[treeSecond];
    }

    /** CITY-10: wall bricks (red, dark clinker, yellow), roofs (deepslate, blackstone, red nether brick, clay), roads, squares. */
    static final String[] WALLS = {"brick", "red_nether_brick", "end_stone_brick", "stone_brick"}, ROOFS_T = {"deepslate_tile", "polished_blackstone_brick", "red_nether_brick", "brick"},
            ROADS = {"setts", "klinker", "basalt"}, SQUARES = {"chequer", "rings", "compass", "herringbone"};
    private int wallTown, roofTown, roadStyle, squareStyle;
    private boolean quartzTown;

    /** A compass lot's colours: mostly the town's, now and then another (so a street is not one colour). */
    private java.util.function.UnaryOperator<String> houseColours() {
        if (p.mut(CityParams.MUT_PLAIN_GROUNDS) || p.mut(CityParams.MUT_MONOTONE)) return null;
        int w = drng.nextDouble() < 0.6 ? wallTown : drng.nextInt(3);   // now and then another brick (the stone a hill town's own: CITY-30)
        int r = drng.nextDouble() < 0.7 ? roofTown : drng.nextInt(ROOFS_T.length);
        if (w == 1 && r == 2) r = 0;
        boolean q = drng.nextDouble() < 0.7 == quartzTown;
        return paletteTransform(w, r, q);
    }

    // Template state substitutions repeat for millions of blocks. Scope to a single plan
    // so a resource-pack change cannot keep stale materials or retain old world data.
    private final Map<Integer, java.util.function.UnaryOperator<String>> paletteTransforms = new HashMap<>();
    private java.util.function.UnaryOperator<String> paletteTransform(int wall, int roof, boolean quartz) {
        int key = (wall * ROOFS_T.length + roof) * 2 + (quartz ? 1 : 0);
        return paletteTransforms.computeIfAbsent(key, ignored -> {
            Map<String,String> states = new HashMap<>();
            java.util.function.Function<String,String> apply =
                    st -> {
                        String id = CityHouses.recolour(st, WALLS[wall], ROOFS_T[roof], quartz);
                        return plan.region == null ? id : plan.region.recolour(id);
                    };
            return state -> states.computeIfAbsent(state, apply);
        });
    }

    /** CITY-9: designs, the town's palettes in order of preference (the first ~45 %, the second ~25 %), its favourite gable. */
    private final Random drng;
    private final int[] palOrder;
    private int favRoof;
    /** CITY-11: the province (CityIdentity.PROVINCES) and the town's kind (CityIdentity.TYPES), set once the ground is read. */
    private final int province;
    private int kind = -1;

    /** Moves palette {@code pal} to place {@code k} of the town's order. */
    private void swapTo(int k, int pal) {
        for (int j = 0; j < palOrder.length; j++) if (palOrder[j] == pal) { palOrder[j] = palOrder[k]; palOrder[k] = pal; return; }
    }

    /** {@code entry}: direction (radians, atan2(dz, dx)) from the centre to where the road arrives. */
    public static CityPlan plan(CityTerrain t, CityParams p, int cx, int cz, double entry, long seed) {
        return drainedPlan(t, p, cx, cz, seed, graded(p, cx, cz, seed, u -> {
            CityPlanner c = new CityPlanner(u, p, cx, cz, seed);
            c.run(entry);
            return c.plan;
        }));
    }

    /**
     * CITY-26 (user 11-05 "我更希望你是把山平缓一点 然后在上面盖有坡度的街道"): the town planned on its ground graded first
     * ({@link CityGrading}: slopes eased to {@code gradeSlope} within the radius, the ring outside held as it lies), then the
     * grading's cut and fill written where the plan writes nothing (cut: cleared to the ground as it lay, turf on top; fill: earth,
     * turf on top). The plan keeps the graded surface ({@code CityPlan.graded}) for the checks.
     */
    private static java.util.function.Function<CityTerrain, CityPlan> graded(CityParams p, int cx, int cz, long seed, java.util.function.Function<CityTerrain, CityPlan> run) {
        if (p.mut(CityParams.MUT_NO_GRADING) || p.gradeSlope <= 0) return run;
        return u -> {
            CityGrading.Surface s = CityGrading.grade(u, cx, cz, p.radius, p.gradeRim, p.gradeSlope, pits(p));
            CityPlan.checkpoint();
            CityPlan plan = run.apply(view(u, s));
            plan.graded = s;
            int given = 0;
            if (plan.size() > 0 && p.version >= 40) {
                var built = plan.collectFootprint(s.x0, s.z0, s.n);   // CITY-34: what the town builds
                if (!p.mut(CityParams.MUT_ROUND_GRADE)) given = CityGrading.release(s, u, built, cx, cz, p.radius, RELEASE_NEAR);
            }
            plan.ponds.addAll(s.ponds);                          // filled by the grade: built over as land, as any puddle
            if (plan.size() == 0) return plan;
            if (p.version >= 40 && !p.mut(CityParams.MUT_NO_FARMS)) {   // CITY-34: the fringe's fields, on the ground as it now lies
                int[] f = CityFarms.lay(plan, s, u, cx, cz, p.radius, seed, keepOff(plan), p.version >= 42 && !p.mut(CityParams.MUT_ONE_CLIMATE) ? p.climate : CityNature.TEMPERATE);
                StringBuilder b = new StringBuilder("farms:");
                for (int k = 1; k < f.length; k++) if (f[k] > 0) b.append(' ').append(CityFarms.NAMES[k]).append(' ').append(f[k]);
                plan.log.add(b + " (" + plan.farm.size() + " columns)");
            }
            long cut = 0, fill = 0;
            for (int x = s.x0; x < s.x0 + s.n; x++)
                for (int z = s.z0; z < s.z0 + s.n; z++) {
                    int l = s.at(x, z), g = u.ground(x, z);
                    if (l == g || l == Integer.MIN_VALUE) continue;
                    if (l < g) {
                        for (int y = l + 1; y <= g; y++) if (plan.get(x, y, z) == null) { plan.set(x, y, z, AIR); cut++; }
                        if (plan.get(x, l, z) == null) { plan.set(x, l, z, TURF); plan.earthTurf.add(CityPlan.pack(x, l, z)); }
                    } else {
                        for (int y = g + 1; y < l; y++) if (plan.get(x, y, z) == null) { plan.set(x, y, z, "minecraft:dirt"); fill++; }
                        if (plan.get(x, l, z) == null) { plan.set(x, l, z, TURF); plan.earthTurf.add(CityPlan.pack(x, l, z)); fill++; }
                    }
                    // what grew on the ground as it lay (grass, flowers, a tall plant's top, cane) goes with it: a hilltop cut
                    // down left its grass and flowers in the air where the ground had been (user 11-05, in the game)
                    if (!p.mut(CityParams.MUT_LEAVE_PLANTS)) clearPlants(plan, x, z, Math.min(l, g), Math.max(l, g));
                }
            if (p.version >= 42) nature(plan, s, u, p, cx, cz, seed);
            if (given > 0) plan.log.add("edge: " + given + " columns of the grade given back as they lay");
            plan.log.add("graded to " + p.gradeSlope + ": cut " + cut + " blocks (" + s.cutCols + " columns, deepest " + s.maxCut + "), fill " + fill + " (" + s.fillCols + " columns, highest " + s.maxFill + ")");
            return plan;
        };
    }

    /**
     * CITY-36 (v42; user 11-13 "研究一下怎么做自然景观"): the earthworks' turf in the land's own (sand in a desert, red sand in the
     * badlands; grass elsewhere), then the land round the town as its climate has it (CityNature), last: on the ground the town and its
     * fields left as it lay.
     */
    private static void nature(CityPlan plan, CityGrading.Surface s, CityTerrain u, CityParams p, int cx, int cz, long seed) {
        String turf = CityNature.turf(p.climate);
        int retinted = 0;
        if (!turf.equals(TURF) && !p.mut(CityParams.MUT_GRASS_TURF))
            for (long k : plan.earthTurf) {
                int x = CityPlan.unpackX(k), y = CityPlan.unpackY(k), z = CityPlan.unpackZ(k);
                String b = plan.get(x, y, z);
                if (b == null || !b.startsWith("minecraft:grass_block")) continue;   // paved or built over since
                plan.set(x, y, z, turf);
                retinted++;
            }
        if (retinted > 0) plan.log.add("earthworks turfed in " + turf + ": " + retinted);
        if (p.mut(CityParams.MUT_NO_NATURE)) return;
        int[] k = CityNature.lay(plan, s, u, p, cx, cz, seed, keepOff(plan));
        plan.natureCount = k;
        StringBuilder b = new StringBuilder("nature (" + CityNature.CLIMATES[p.climate] + "):");
        for (int i = 0; i < k.length; i++) if (k[i] > 0) b.append(' ').append(CityNature.KINDS[i]).append(' ').append(k[i]);
        plan.log.add(b + " (" + plan.nature.size() + " columns)");
    }

    /**
     * CITY-37 (v43; user 11-13 "研究一下怎么做 ... 工地建筑"): a lot takes a building site instead of its house - away from the main
     * street and the square, the harbour and the naval base, not a landmark's, in the outer 70 % of the town, big enough
     * (CitySites.MIN_W x MIN_D): one such lot in 5 by its place, and the third of them if none has been yet (every town that has
     * the lots has a site); 3 a town at most, the capital 6. The lots seen in {@code CityPlan.siteLots}.
     */
    private boolean site(int[] rect, int facing) {
        if (p.version < 43 || !CitySites.fits(rect, facing)) return false;
        if (plan.sites.size() >= (p.capital ? 6 : 3)) return false;
        if (Math.hypot((rect[0] + rect[2]) / 2.0 - cx, (rect[1] + rect[3]) / 2.0 - cz) < p.radius * 0.3) return false;
        plan.siteLots++;
        if (p.mut(CityParams.MUT_NO_SITES)) return false;
        return Math.floorMod(CitySites.mix(seed ^ 0x517EL, rect[0], rect[1]), 5) == 0 || (plan.sites.isEmpty() && plan.siteLots >= 3);
    }

    /** CITY-34: the ground this near what is built keeps its grade (the blend's reach: the faces and slopes round it stay as made). */
    public static final int RELEASE_NEAR = 6;

    /** CITY-34: the ground of the town's own the fields keep off even where the plan writes nothing on it. */
    private static Set<Long> keepOff(CityPlan plan) {
        Set<Long> off = new HashSet<>(plan.fortZone);
        off.addAll(plan.monument);
        off.addAll(plan.rail);
        off.addAll(plan.runway);
        off.addAll(plan.airportBanks.keySet());
        off.addAll(plan.portWater);
        off.addAll(plan.harbour);
        off.addAll(plan.naval);
        if (plan.station != null) off.addAll(plan.station.zone());
        if (plan.airport != null) off.addAll(plan.airport.zone());
        for (int[] f : plan.flak) for (int x = f[1] - 8; x <= f[1] + 8; x++) for (int z = f[2] - 8; z <= f[2] + 8; z++) off.add(CityPlan.cell(x, z));
        // the way the road comes in (on from the main street's end, away from the centre) and the railway goes out (on along the
        // station's track from its outer end): 8 either side, out past the fields
        if (!plan.streets.isEmpty()) {
            CityPlan.Street m = plan.streets.get(0);
            corridor(off, m.x[0], m.z[0], m.x[0] - plan.cx, m.z[0] - plan.cz, 8);
            corridor(off, m.x[m.n() - 1], m.z[m.n() - 1], m.x[m.n() - 1] - plan.cx, m.z[m.n() - 1] - plan.cz, 8);
        }
        if (plan.station != null) {
            CityStation st = plan.station;
            int ax = st.x(CityStation.LENGTH, 0), az = st.z(CityStation.LENGTH, 0);
            corridor(off, ax, az, ax - st.x(0, 0), az - st.z(0, 0), 6);
        }
        return off;
    }

    /** CITY-34: the cells within {@code w} of the ray from (x, z) along (dx, dz), 60 blocks out. */
    private static void corridor(Set<Long> off, double x, double z, double dx, double dz, int w) {
        double l = Math.hypot(dx, dz);
        if (l < 1e-6) return;
        dx /= l; dz /= l;
        for (int t = -w; t <= 60; t++)
            for (int k = -w; k <= w; k++) off.add(CityPlan.cell((int) Math.round(x + dx * t - dz * k), (int) Math.round(z + dz * t + dx * k)));
    }

    /** CITY-26: how high what grows on the ground reaches (a tall flower's top, sugar cane, a cactus). */
    static final int PLANTS = 3;

    /**
     * CITY-26: a column whose ground went from {@code from} to its new level (or the other way): the plants of the ground as it lay -
     * up to PLANTS over the higher of the two - cleared where the plan leaves the column alone, so nothing grows in the air over a
     * cut or pokes half out of a fill.
     */
    static void clearPlants(CityPlan plan, int x, int z, int low, int high) {
        for (int y = low + 1; y <= high + PLANTS; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, AIR);
    }

    /** CITY-26: the ground graded (the surface's level where it has one), its water and the rest as they lie. */
    static CityTerrain view(CityTerrain u, CityGrading.Surface s) {
        return new CityTerrain() {
            @Override public int ground(int x, int z) { int l = s.at(x, z); return l == Integer.MIN_VALUE ? u.ground(x, z) : l; }
            @Override public int water(int x, int z) { return u.water(x, z); }
            @Override public int seaLevel() { return u.seaLevel(); }
            @Override public boolean blocked(int x, int z) { return u.blocked(x, z); }
            @Override public boolean channel(int x, int z) { return u.channel(x, z); }
        };
    }

    static final String AIR = CityPlan.AIR, TURF = "minecraft:grass_block[snowy=false]";

    /**
     * CITY-3: the main street starts exactly where the road ends (its last built centreline point, outside the city disc) at the
     * road's level, so street and road meet without a gap or a step.
     */
    public static CityPlan plan(CityTerrain t, CityParams p, int cx, int cz, int roadX, int roadZ, int roadY, long seed) {
        return drainedPlan(t, p, cx, cz, seed, graded(p, cx, cz, seed, u -> {
            CityPlanner c = new CityPlanner(u, p, cx, cz, seed);
            c.roadX = roadX; c.roadZ = roadZ; c.roadY = roadY; c.hasRoad = true;
            c.run(Math.atan2(roadZ - cz, roadX - cx));
            return c.plan;
        }));
    }

    /**
     * CITY-39 (v45): the half width of the widest dry pit or trench (a ravine, a cave's mouth) filled to its rim before the grade
     * ({@link CityGrading#grade} step 0c); none before v45 or under MUT_RAVINE_CONE.
     */
    static final int PIT_REACH = 12;

    static int pits(CityParams p) {
        return p.version >= 45 && !p.mut(CityParams.MUT_RAVINE_CONE) ? PIT_REACH : 0;
    }

    /** CITY-21 §11: standing water at most this deep is drained for a capital on a swamp (earth up to the water's surface). */
    public static final int DRAIN_DEPTH = 3;

    /**
     * CITY-21 §11 (user 11-04 "反正没有一个合适的地方就积极主动去改地形"): a capital is planned on its ground drained - every pool at most
     * DRAIN_DEPTH deep filled to its surface, the earth written where the plan writes nothing - when its middle is a swamp
     * ({@link #swampy}), or when its plan on the ground as it lies comes out empty or without its airport. Other towns as they lie.
     */
    private static CityPlan drainedPlan(CityTerrain t, CityParams p, int cx, int cz, long seed, java.util.function.Function<CityTerrain, CityPlan> run) {
        CityPlan.checkpoint();
        if (p.version >= 55) t = new CityChannels(t, cx, cz, p.radius);
        boolean drain = p.capital && swampy(t, cx, cz, p.radius);
        CityPlan plan = run.apply(drain ? drained(t) : t);
        if (!drain && p.capital && (plan.size() == 0 || plan.airport == null && !p.mut(CityParams.MUT_NO_AIRPORT))) {
            CityPlan again = run.apply(drained(t));
            if (again.size() > 0 && (again.airport != null || p.mut(CityParams.MUT_NO_AIRPORT))) {
                again.log.add(0, "drained after a plan on the ground as it lies came out " + (plan.size() == 0 ? "empty" : "without its airport"));
                plan = again;
                drain = true;
            }
        }
        if (drain) {
            int n = 0, r = p.radius + 16;
            for (int x = cx - r; x <= cx + r; x++)
                for (int z = cz - r; z <= cz + r; z++) {
                    if (Math.hypot(x - cx, z - cz) > r || !shallow(t, x, z)) continue;
                    int g = t.ground(x, z), w = t.water(x, z);
                    for (int y = g + 1; y < w; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, "minecraft:dirt");
                    if (plan.get(x, w, z) == null) plan.set(x, w, z, "minecraft:grass_block[snowy=false]");
                    if (!p.mut(CityParams.MUT_LEAVE_PLANTS)) clearPlants(plan, x, z, g, w);   // CITY-26: lily pads and reeds over the pool
                    n++;
                }
            plan.log.add("ground drained: " + n + " columns of water at most " + DRAIN_DEPTH + " deep filled");
        }
        CityCivic.signs(plan);
        return plan;
    }

    /** CITY-21 §11: a capital's middle (half its radius) is a swamp: shallow water at its centre or over a sixth of it. */
    public static boolean swampy(CityTerrain t, int cx, int cz, int r) {
        if (shallow(t, cx, cz)) return true;
        int n = 0, wet = 0;
        for (int x = cx - r / 2; x <= cx + r / 2; x += 6)
            for (int z = cz - r / 2; z <= cz + r / 2; z += 6) {
                if (Math.hypot(x - cx, z - cz) > r / 2.0) continue;
                n++;
                if (shallow(t, x, z)) wet++;
            }
        return wet * 6 > n;
    }

    static boolean shallow(CityTerrain t, int x, int z) {
        return !t.channel(x, z) && t.wet(x, z) && t.water(x, z) - t.ground(x, z) <= DRAIN_DEPTH;
    }

    /** CITY-21 §11: the ground with its shallow water drained (filled to the water's surface). */
    public static CityTerrain drained(CityTerrain t) {
        return new CityTerrain() {
            @Override public int ground(int x, int z) { return shallow(t, x, z) ? t.water(x, z) : t.ground(x, z); }
            @Override public int water(int x, int z) { return shallow(t, x, z) ? Integer.MIN_VALUE : t.water(x, z); }
            @Override public int seaLevel() { return t.seaLevel(); }
            @Override public boolean blocked(int x, int z) { return t.blocked(x, z); }
            @Override public boolean channel(int x, int z) { return t.channel(x, z); }
        };
    }

    /**
     * CITY-11: who the town is, {name, kind, province} (CityIdentity.TYPES, PROVINCES), from its ground and seed without planning
     * it - the same as its plan's (the game's entry title for a town whose plan is not in memory, from its saved snapshot).
     */
    public static String[] who(CityTerrain t, CityParams p, int cx, int cz, long seed) {
        CityPlan.checkpoint();
        if (p.version >= 55) t = new CityChannels(t, cx, cz, p.radius);
        if (p.capital && swampy(t, cx, cz, p.radius)) t = drained(t);   // CITY-21 §11: as its plan sees it
        if (!p.mut(CityParams.MUT_NO_GRADING) && p.gradeSlope > 0) t = view(t, CityGrading.grade(t, cx, cz, p.radius, p.gradeRim, p.gradeSlope, pits(p)));   // CITY-26: graded, as its plan sees it
        CityPlanner c = new CityPlanner(t, p, cx, cz, seed);
        c.ponds();
        c.waterDistance();
        c.identity(seed);
        return new String[]{c.plan.name, c.plan.kind, c.plan.province};
    }

    private boolean hasRoad;
    private int roadX, roadZ, roadY;
    /** Extra reach of the main street beyond the city radius, out to where the road ends. */
    static final int ENTRY_SLACK = 14;
    /**
     * Planner version (5 = CITY-5). A city keeps the version it began building with ({@code CampaignCityData}): it is re-planned from
     * its snapshot after a restart, and another planner would give another plan over the half-built one. Raise this whenever a
     * change alters the plan for the same snapshot and seed.
     */
    public static final int VERSION = 57; // v57 trunk-road entrances and lot boundaries // v56 local riparian decoration // v55 regional growth and water protection // v54 regional identity and street blocks // v53 neighbourhoods  // v52 extends the capital runway. v51 CITY-46: the streets wide enough for a tank to find its way (side streets 15 wall to wall, the main street 19; was 11, 15), nothing standing in the mouth of a street (v50: CITY-43: the houses lit within (no dark corner a zombie spawns in), their banners hung on a wall, their lanterns on a chain, their paths and plants where they stay; CITY-45: the capital as Stalingrad was - its mill a ruin, a block of flats fallen in at one end, its theatre and cathedral each behind a square of its own; no showpiece a solid mass a bomb's repair takes for ground (v49: CITY-44: a city's showpieces with its big buildings - a Gothic department store with its corner tower and spire, a theatre behind its portico, the House of Specialists, a grain elevator, a cathedral of onion domes (v48: CITY-42: the big buildings of a city fought over street by street - the department store on a street corner (its corner rounded, a rotunda over it), a store of ribbon windows, blocks of flats, a steam mill - before the houses (v47: CITY-41: the yards behind the houses built on - workshops, stables and storehouses, a path to each from the street (v46: CITY-40: the capital's grid no side street alongside another nearer than a block of two rows of houses back to back; a turned house on a diagonal front its door in a bay (v45: CITY-39: the ground far from every street given a street of its own (gap streets: the sectors a bay or a pond cut off the rings) (v44: CITY-38: high buildings - the capital 4, a big town 1 - near the middle on the main street, the square and the avenues (v43: CITY-37: a few lots in every town a building site (a pit, piles, walls going up, topped out) (v42: CITY-36: the land round the town as its biome has it - woods, a tree row on the road out, reeds and willows by the water, boulders, dry plants - written softly in the game; earthworks turfed and fields hedged as the land is (v41: CITY-35: every town's edge uneven, not the capital's alone (v40: CITY-34: the grade given back where nothing is built, the capital's rings round its old town only, a grid of blocks beyond out to an uneven edge (radius 300), fields round the town, a tram's span wire only on two masts (v39 and v38 made again as they were: forVersion) (v39: CITY-32: the main street wider (carriageway 13 for 9; a v38 plan is made again as it was: forVersion) (v38: PL-016 S4a: every town's air defence (2 heavy + 3 light pairs), the capital's 20 guns (7 light pairs, it had 10), the guns' muzzles in the plan (v37: CITY-30: the town's style by its ground (v36: CITY-29: the quay on two levels, a marina; v35: CITY-28: the great port's freight line off the station; v34: CITY-27: a bay's or an estuary's great port; v33: CITY-26 (in the game): the plants of ground cut or filled cleared, crane girders joined, a landmark's door along the compass; v32: CITY-26: the ground graded first, slopes run out, steps faced, shores walled and railed, more bridges; v31: CITY-24: the capital's round square, its landmark, avenues and their streets; v30: CITY-21 §11: a street making for its goal no longer circles a knoll; v29: ground made for the airport, its banks, swamps drained, leaks onto it closed; CITY-21 §10: levelled harder; CITY-23: the terminal within; CITY-22: the airport's facilities; CITY-21: the capital's airport; CITY-20: a bigger port; CITY-19: the naval base's own buildings; CITY-18: port-town buildings, roof slots closed; CITY-17: a railway station in every town; CITY-16: junctions paved, step slabs, masonry faces, radius 120; CITY-15: furnished, stairs, doors))))))))))))))

    /** CITY-32: a town planned by this version or by v39 / v38, whose plan this planner makes again exactly (forVersion). */
    public static boolean compatible(int version) {
        return version == VERSION || version == 56 || version == 55 || version == 54 || version == 53 || version == 52 || version == 51 || version == 50 || version == 49 || version == 48 || version == 47 || version == 46 || version == 45 || version == 44 || version == 43 || version == 42 || version == 41 || version == 40 || version == 39 || version == 38;
    }

    /** CITY-32: the parameters a town planned by {@code version} was planned with (v38: the main street as wide as the others). */
    public static void forVersion(CityParams p, int version) {
        if (version <= 50) { p.streetHalf = 4; p.pavement = 1; p.mainHalf = 6; p.branchEvery = 40; }   // CITY-46 (v51): the streets were 11 and 15 wide, 40 apart
        if (version == 38) p.mainHalf = p.streetHalf;
        p.version = version;                                   // CITY-34 (v40): v39 and older graded to the radius, the capital round
    }

    /** CITY-32: the main street's carriageway half width (MUT_NARROW: every street's 2). */
    private int mainHw() {
        if (p.mut(CityParams.MUT_NARROW)) return 2;
        return p.mut(CityParams.MUT_NARROW_MAIN) ? p.streetHalf : Math.max(p.streetHalf, p.mainHalf);
    }

    /** CITY-32: the carriageway half width of this street: the main street's (kind 0: the main street, the capital's axis) or hw. */
    private int half(CityPlan.Street st, int hw) {
        return st != null && st.kind == 0 ? mainHw() : hw;
    }

    private void run(double entry) {
        // Identity-only requests (who) never lay streets.
        streetLevels = new HeightEdits(cx, cz, p.radius);
        axis = entry;                                            // CITY-35: the edge reaches out along the main street
        towers = p.version < 44 || p.mut(CityParams.MUT_NO_TOWERS) ? 0 : p.capital ? 4 : p.radius >= 150 ? 1 : 0;
        boolean big = p.version >= 48 && !p.mut(CityParams.MUT_NO_GRAND), bigTown = p.capital || p.radius >= GRAND_TOWN_RADIUS;   // CITY-42
        univLeft = big && p.capital ? 1 : 0;
        deptLeft = big ? (p.capital ? 2 : bigTown ? 1 : 0) : 0;
        blockLeft = big ? (p.capital ? 4 : bigTown ? 2 : 0) : 0;
        millLeft = big && bigTown ? 1 : 0;
        boolean art = p.version >= 49 && !p.mut(CityParams.MUT_NO_ART);   // CITY-44
        gothicLeft = art && p.capital ? 1 : 0;
        theatreLeft = art && bigTown ? 1 : 0;
        specLeft = art ? (p.capital ? 2 : bigTown ? 1 : 0) : 0;
        soborLeft = art && bigTown ? 1 : 0;
        elevLeft = art && bigTown ? 1 : 0;
        ponds();
        waterDistance();
        identity(seed);
        if (plan.region != null && !p.capital) {
            switch (plan.region.role) {
                case COLLEGE -> { if (big) univLeft = 1; if (art) theatreLeft = 1; }
                case NEW -> { if (big) blockLeft += 2; if (art) specLeft++; }
                case STEEL, OIL, MINE -> { if (big) millLeft++; if (art) soborLeft = 0; }
                case OLD -> { if (art) gothicLeft = 1; blockLeft = 0; }
                case GRAIN -> { if (art) elevLeft++; }
                case TRADE, PORT -> { if (big) deptLeft++; }
                default -> { }
            }
        }
        findPort();                                              // CITY-27: a bay's or an estuary's water for a great port
        airportSite(entry);                                      // CITY-21: the capital's airport's ground (first: the largest; CITY-21 §11 before a fort too)
        if (kind == CityIdentity.FORTRESS && !p.mut(CityParams.MUT_NO_IDENTITY)) fortSite(entry);   // CITY-11: its ground kept from the streets
        stationSite(entry);                                      // CITY-17: the station's ground too
        CityPlan.Street main = mainStreet(entry);
        if (main == null) { plan.log.add("no main street (water or edge at the centre)"); return; }
        int hw = p.mut(CityParams.MUT_NARROW) ? 2 : p.streetHalf;
        if (etoile()) main = squareSite(main);                   // CITY-24: the round square's site, the street level over it
        if (!lay(main, hw)) { plan.log.add("main street not laid"); return; }
        main = plan.streets.get(plan.streets.size() - 1);   // as laid (its record may have been cut)
        laying = 1;
        int centre = sqR > 0 ? nearest(main, sqX, sqZ) : nearest(main, cx, cz);   // CITY-24: the round square's middle (on the axis, off the centre when it must)
        if (sqR > 0 && Math.hypot(main.x[centre] - sqX, main.z[centre] - sqZ) > 1) { plan.log.add("square: the main street was cut short of it"); sqR = 0; centre = nearest(main, cx, cz); }
        if (sqR > 0) etoileSquare();
        else plaza(main.x[centre], main.z[centre], main.level[centre]);
        airportBanks();                                          // CITY-21 §11
        if (sqR > 0 && riverTown) avenues(hw, true);             // CITY-24: a river capital's cross avenue out of the square (CITY-24b: radials otherwise)
        // CITY-5: a naval base's ground is set aside before the side streets take the shore, and its street laid first
        // the naval base is a sea port's: a random world (seed -2586880968916184236, zone 0) put a dry dock, slipway and breakwater on
        // a narrow river, and the river town's rows inland found no room (4 streets, 14 houses)
        portSite();                                              // CITY-27: the great port's quay and street kept from the side streets
        if (!p.mut(CityParams.MUT_NO_NAVAL) && seaTown && navalSite()) navalStreet(main, hw);
        List<CityPlan.Street> sides = new ArrayList<>(), cross = new ArrayList<>();
        List<CityPlan.Street> quays = new ArrayList<>(), far = new ArrayList<>();
        if (riverTown) {
            riverStreets(main, centre, hw, quays, sides, cross);   // CITY-8 (user 11-03 "依河而建"): the streets follow the river
            if (sqR > 0) avenues(hw, false);                     // CITY-24: the diagonals, once the side streets stand
        } else {
            if (sqR > 0) {
                // CITY-24b: radials and rings round the square, not a grid; beyond the outermost ring (the square may stand off the
                // centre) side streets off the main street as in any town
                double outer = radiant(main, hw, sides) + RING_GAP / 2.0;
                CityPlan.Street m0 = main;
                comb(main, centre, hw, sides, cross, i -> Math.hypot(m0.x[i] - sqX, m0.z[i] - sqZ) > outer);
                if (lobed()) {                                   // CITY-34: beyond the rings a grid off every radial too
                    List<CityPlan.Street> radials = new ArrayList<>(avenues);
                    radials.addAll(midStreets);
                    for (CityPlan.Street rad : radials) comb(rad, -1, hw, sides, cross, i -> Math.hypot(rad.x[i] - sqX, rad.z[i] - sqZ) > outer);
                }
            } else comb(main, centre, hw, sides, cross, null);
            // CITY-8 (user 11-03 "海岸城和山地城太小了"): a larger town grows a ring further out: from each cross street (the far edge of
            // the grid) side streets on outward, a cross street closing each new block. Only outward, never through a block already
            // laid (a second level of streets inside the grid cut its blocks and the street walls lost more than the town gained).
            if (p.grid && !p.mut(CityParams.MUT_ORGANIC) && !p.mut(CityParams.MUT_SPARSE)) {
                int added = rings(new ArrayList<>(cross), main, hw, sides, cross, false);
                if (added > 0) plan.log.add("outer ring streets " + added);
            }
        }
        boolean great = greatPort(hw);                           // CITY-27: on a bay or an estuary the great port, not the one pier
        CityPlan.Street quay = p.mut(CityParams.MUT_NO_HARBOUR) || riverTown || great ? null : harbour(main, hw);
        if (naval) navalBuild();
        if (riverTown) {
            for (CityPlan.Street q : quays) riverWorks(q, hw);
            havenAlong(quays, hw);
        }
        else if (!p.mut(CityParams.MUT_NO_WATERFRONT)) waterfronts(hw, quays, far);
        station();                                               // CITY-17: before the landmarks and houses take the frontage
        // CITY-39: the gap streets once the streets, the port and the station stand, before the freight line (it makes its level
        // crossings and bridges over every street there is; a gap street laid after it ran over its track) and the airport's works
        if (p.version >= 45 && !p.mut(CityParams.MUT_NO_GAP_STREETS)) gapStreets(hw, sides);
        freight();                                               // CITY-28: the great port's freight line off the station's track
        airport();                                               // CITY-21
        if (p.capital) flak(hw);                                 // CITY-25: the capital's anti-aircraft positions, before the lots
        if (plan.region != null) placeSpecial(6, hw);
        placeSpecial(1, hw);                                     // CITY-9: a tower mill and a water tower, before the houses take the frontage
        placeSpecial(2, hw);
        if (!p.mut(CityParams.MUT_NO_IDENTITY)) identityWorks(hw);   // CITY-11: what this kind of town has and shows from afar
        if (!p.capital) flak(hw);                                // PL-016 S4a: a town's, after its mills, tower, lighthouse and fort, before the lots
        if (p.version >= 54) districts = new CityDistricts(plan, seed, kind, this::wd);
        if (riverTown && !p.mut(CityParams.MUT_NO_LANDMARKS)) {
            // CITY-8 river towns: the landmarks first (compass lots, where a straight enough stretch has room), before the turned
            // houses fill the street walls
            landmarksOnly = true;
            lots(main, hw, true, centre, false, true);
            for (CityPlan.Street b : sides) lots(b, hw, false, -1, false, true);
            for (CityPlan.Street b : cross) lots(b, hw, false, -1, false, true);
            landmarksOnly = false;
        }
        // CITY-17: the church takes its frontage first, near the square (a pass of lots for it alone: on the main street within half
        // the town, then any street within three fifths). Its one design is 36 wide; left to the house lots it found no room once a
        // station's ground had shortened a side street and every block after it changed.
        if (!p.mut(CityParams.MUT_NO_LANDMARKS) && !riverTown) {
            landmarksOnly = true;
            huntR = 0.5;
            lots(main, hw, true, centre, false, true);
            huntR = 0.6;
            for (CityPlan.Street b : sides) if (churches > 0) lots(b, hw, false, -1, false, true);
            for (CityPlan.Street b : cross) if (churches > 0) lots(b, hw, false, -1, false, true);
            huntR = 0;
            landmarksOnly = false;
        }
        // CITY-42: the big buildings take their frontage before the houses: the department store a corner on the main street, the
        // other stores, the blocks of flats, the mill out from the middle (a pass of lots for them alone, as the church's)
        if (univLeft + deptLeft + blockLeft + millLeft + gothicLeft + theatreLeft + specLeft + soborLeft + elevLeft > 0) {
            landmarksOnly = true;
            grandHunt = true;
            lots(main, hw, true, centre, false, true);
            grand = true;
            if (ring != null) lots(ring, hw, false, -1, false, true);
            for (CityPlan.Street av : avenues) lots(av, hw, false, -1, false, true);
            grand = false;
            for (CityPlan.Street b : sides) lots(b, hw, false, -1, false, true);
            for (CityPlan.Street b : cross) lots(b, hw, false, -1, false, true);
            for (CityPlan.Street b : far) lots(b, hw, false, -1, false, true);
            // CITY-46 (v51): a theatre or cathedral still wanted looks further out once (the streets wider and laid otherwise, the
            // blocks of flats had taken mc-river-hills' frontage within reach of its cathedral)
            if (p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) && theatreLeft + soborLeft > 0) {
                showReach = 0.2;
                lots(main, hw, true, centre, false, true);
                for (CityPlan.Street b : sides) lots(b, hw, false, -1, false, true);
                for (CityPlan.Street b : cross) lots(b, hw, false, -1, false, true);
                for (CityPlan.Street b : far) lots(b, hw, false, -1, false, true);
                showReach = 0;
            }
            grandHunt = false;
            landmarksOnly = false;
            plan.log.add("grand buildings: univermag " + grandCount(CityGrand.UNIVERMAG) + ", dept " + grandCount(CityGrand.DEPT) + ", block " + grandCount(CityGrand.BLOCK) + ", mill " + grandCount(CityGrand.MILL)
                    + "; gothic " + grandCount(CityArt.GOTHIC) + ", theatre " + grandCount(CityArt.THEATRE) + ", spec " + grandCount(CityArt.SPEC) + ", sobor " + grandCount(CityArt.SOBOR) + ", elevator " + grandCount(CityArt.ELEVATOR) + "; ruins " + grandCount(CityRuins.RUIN)
                    + "; misses " + GRANDWHY.toString().replace(";", ","));
        }
        if (navalStreet != null) lots(navalStreet, hw, false, -1, naval);
        for (CityPlan.Street ps : plan.portStreets) lots(ps, hw, false, -1, true);   // CITY-27: the port street's warehouses
        if (quay != null) lots(quay, hw, false, -1, true);      // CITY-8: after every street is laid (a quay street once ran over its lots)
        for (CityPlan.Street q : quays) lots(q, hw, false, -1, true);
        grand = true;                                            // CITY-24: the houses round the square face it, then the avenues'
        if (ring != null) lots(ring, hw, false, -1, false);
        for (CityPlan.Street av : avenues) lots(av, hw, false, -1, false);
        grand = false;
        lots(main, hw, true, centre, false);
        for (CityPlan.Street b : sides) lots(b, hw, false, -1, false);
        for (CityPlan.Street b : cross) lots(b, hw, false, -1, false);
        for (CityPlan.Street b : far) lots(b, hw, false, -1, false);
        if (!p.mut(CityParams.MUT_NO_INFILL)) {               // CITY-7: close the gaps in the street walls
            int before = plan.houses.size();
            if (navalStreet != null) lots(navalStreet, hw, false, -1, naval, true);   // CITY-19: the base's big buildings, cut back too
            for (CityPlan.Street ps : plan.portStreets) lots(ps, hw, false, -1, true, true);
            if (quay != null) lots(quay, hw, false, -1, true, true);
            for (CityPlan.Street q : quays) lots(q, hw, false, -1, true, true);
            grand = true;
            if (ring != null) lots(ring, hw, false, -1, false, true);
            for (CityPlan.Street av : avenues) lots(av, hw, false, -1, false, true);
            grand = false;
            lots(main, hw, true, centre, false, true);
            for (CityPlan.Street b : sides) lots(b, hw, false, -1, false, true);
            for (CityPlan.Street b : cross) lots(b, hw, false, -1, false, true);
            for (CityPlan.Street b : far) lots(b, hw, false, -1, false, true);
            plan.log.add("infill " + (plan.houses.size() - before) + " houses");
        }
        if (naval) {
            Map<String, Integer> navy = new java.util.TreeMap<>();
            for (CityPlan.House hh : plan.houses) if (!hh.type.startsWith("angled:") && CityHouses.kindOf(hh.type).equals("navy")) navy.merge(CityHouses.template(hh.type).name, 1, Integer::sum);
            plan.log.add("naval base buildings " + navy);
        }
        if (!p.mut(CityParams.MUT_NO_LANDMARKS)) {
            plan.log.add("landmark misses " + LMWHY.toString().replace(";", ","));
            plan.log.add("lot misses " + LOTWHY.toString().replace(";", ","));
            plan.log.add("landmarks: church " + (1 - churches) + ", park " + (1 - parks) + ", tram stops " + (2 - tramStops) + ", factories " + (factoriesWanted - factories)
                    + "; tram rails " + (riverTown ? tramAlong(main, hw) : tram(main, hw)) + "; corner details " + corners(hw) + (p.version >= 46 ? "; door bays " + doorBays : ""));
        }
        waterRows = null;
        if (p.version >= 47 && !p.mut(CityParams.MUT_NO_YARDS) && (p.capital || p.radius >= YARD_TOWN_RADIUS)) yards();   // CITY-41: once every lot stands
        spanBridges();
        for (Runnable r : later) r.run();
        // CITY-16 (user 11-03 screenshots: "路与路之间的衔接不是很好", doors on a hill above a strip of earth and grass steps): the
        // pockets between streets and the strips between a street and a raised lot paved, every one-block rise of the network slabbed
        if (!p.mut(CityParams.MUT_ROUGH_JOINS)) plan.log.add("joins " + joins() + ", step slabs " + stepSlabs());
        blend();
        if (!p.mut(CityParams.MUT_ROUGH_JOINS)) plan.log.add("masonry faces " + faces());
        if (!p.mut(CityParams.MUT_OPEN_SHORES)) shores();       // CITY-26: the water's stone edge and its parapet, before the gardens
        plan.log.add("gardens " + gardens());
        lamps(hw);
        if (gradedGround && !p.mut(CityParams.MUT_ROUGH_JOINS)) plan.log.add("steps faced " + faceSteps());   // CITY-26: last, over what every pass left
        // CITY-15: a door left against a wall (a lot cut back to its block: the back door on the next lot's wall) is walled up
        if (!p.mut(CityParams.MUT_EMPTY_HOUSES)) plan.log.add("doors walled up " + CityInteriors.backDoors(plan, p.mut(CityParams.MUT_ROUGH_JOINS) ? null : this::g, p.version >= 46));
        plan.log.add("girders turned " + girders());          // CITY-26 (user 11-05, in the game): the cranes' arms and beams lie as beams
        if (freightLine != null) plan.log.add("freight line touched up " + freightTouchUp());   // CITY-28: last, over what every pass left
        plan.log.add("junction cells ramped " + ramped);
        // The last write to each coordinate defines construction order. Replay the old
        // loose-span pass first, then clear the remaining links in place before publishing.
        if (p.version >= 51 && !spansAsBefore()) {
            List<int[]> loose = CityTramWires.loose(plan);
            for (int[] l : loose) plan.set(l[0], l[1], l[2], CityPlan.AIR);
            if (!loose.isEmpty()) plan.log.add("loose span links taken down " + loose.size());
        }
        plan.retireTramLinks();
        plan.log.add("streets " + plan.streets.size() + ", houses " + plan.houses.size() + ", blocks " + plan.size());
    }

    /**
     * CITY-26 (user 11-05, in the game: the pier crane's arm a row of upright posts): Create's girder written bare is its default, a
     * pole. Each girder with a girder beside it is a beam along that axis (both: a crossing), joined to a girder over or under it
     * (a mast's head, a gantry's legs); one with none beside it stays a pole. Returns the girders made beams.
     */
    private int girders() {
        List<int[]> at = new ArrayList<>();
        plan.forEach((x, y, z, id) -> { if (id.equals(CityBlocks.GIRDER)) at.add(new int[]{x, y, z}); });
        int n = 0;
        for (int[] q : at) {
            int x = q[0], y = q[1], z = q[2];
            boolean ax = isGirder(x - 1, y, z) || isGirder(x + 1, y, z), az = isGirder(x, y, z - 1) || isGirder(x, y, z + 1);
            if (!ax && !az) continue;
            plan.set(x, y, z, CityBlocks.GIRDER + "[bottom=" + isGirder(x, y - 1, z) + ",top=" + isGirder(x, y + 1, z) + ",x=" + ax + ",z=" + az + "]");
            n++;
        }
        return n;
    }

    private boolean isGirder(int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b != null && b.startsWith(CityBlocks.GIRDER);
    }

    // ------------------------------------------------------------------ ground

    /** The level lookup never enumerates entries. Grid the bounded, dense core
     * and retain ordinary map semantics for long approaches outside the city. */
    private static final class HeightEdits {
        private final int x0, z0, width;
        private final Integer[] values;
        private final Map<Long,Integer> outside = new HashMap<>();

        HeightEdits(int cx, int cz, int radius) {
            int half = Math.min(1024, radius) + ENTRY_SLACK + 16;
            x0 = cx - half;
            z0 = cz - half;
            width = 2 * half + 1;
            values = new Integer[width * width];
        }
        void put(long c, int y) {
            int x = CityPlan.cellX(c) - x0, z = CityPlan.cellZ(c) - z0;
            if (x >= 0 && x < width && z >= 0 && z < width) values[x * width + z] = y;
            else outside.put(c, y);
        }
        void remove(long c) {
            int x = CityPlan.cellX(c) - x0, z = CityPlan.cellZ(c) - z0;
            if (x >= 0 && x < width && z >= 0 && z < width) values[x * width + z] = null;
            else outside.remove(c);
        }
        boolean containsKey(long c) { return get(c) != null; }
        Integer get(long c) {
            int x = CityPlan.cellX(c) - x0, z = CityPlan.cellZ(c) - z0;
            if (x >= 0 && x < width && z >= 0 && z < width) return values[x * width + z];
            return outside.isEmpty() ? null : outside.get(c);
        }
    }

    // Keep the published map and its insertion order for traversal and saved layouts.
    // The planner alone owns this dense lookup for the many repeated street probes.
    private void putStreet(long cell, int level) {
        plan.street.put(cell, level);
        streetLevels.put(cell, level);
    }

    private void removeStreet(long cell) {
        plan.street.remove(cell);
        streetLevels.remove(cell);
    }

    private int g(int x, int z) {
        Integer v = h.get(CityPlan.cell(x, z));
        if (v != null) return v;
        if (!plan.ponds.isEmpty() && plan.ponds.contains(CityPlan.cell(x, z))) return Math.max(t.water(x, z), t.ground(x, z));   // a filled puddle: its surface
        if (!spanLevel.isEmpty()) { Integer sl = spanLevel.get(CityPlan.cell(x, z)); if (sl != null) return sl; }   // a bridge's corridor: its deck
        return t.ground(x, z);
    }

    /**
     * CITY-8 (user 11-03 "mc里面地形没有你想的那么理想"): real ground inside a town is dotted with puddles and small ponds (aquifer
     * pockets, one to a few dozen columns): every street that touched one stopped and the town never grew. Water bodies of fewer
     * than {@code PONDS} columns that do not reach the edge of the town's square count as land (filled where built over).
     */
    static final int PONDS = 64;

    private void ponds() {
        int r = p.radius + ENTRY_SLACK + 8;
        CityColumns.SetView seen = new CityColumns.SetView();
        int scanned = 0;
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++) {
                if ((scanned++ & 4095) == 0) CityPlan.checkpoint();
                long c0 = CityPlan.cell(x, z);
                if (seen.contains(c0) || !t.wet(x, z) || t.channel(x, z)) continue;
                // the whole water body (within the town's square): a river or the sea is far bigger than a puddle; an early stop
                // left the rest of a river unmarked, and its pieces were taken for puddles and built over (user 11-03)
                List<Long> comp = new ArrayList<>();
                CityColumns.SetView compSet = new CityColumns.SetView();
                ArrayDeque<Long> q = new ArrayDeque<>();
                q.add(c0); seen.add(c0); compSet.add(c0);
                boolean edge = false;
                while (!q.isEmpty()) {
                    if ((scanned++ & 2047) == 0) CityPlan.checkpoint();
                    long c = q.poll();
                    comp.add(c);
                    int qx = CityPlan.cellX(c), qz = CityPlan.cellZ(c);
                    if (Math.abs(qx - cx) >= r || Math.abs(qz - cz) >= r) { edge = true; continue; }
                    for (int[] d : ROAD_NEIGHBOURS) {
                        int nx = qx + d[0], nz = qz + d[1];
                        long m = CityPlan.cell(nx, nz);
                        if (!t.wet(nx, nz)) continue;
                        if (!seen.contains(m)) { seen.add(m); compSet.add(m); q.add(m); }
                        else if (!compSet.contains(m)) edge = true;   // joined (round the outside) to a water body already seen: not a puddle
                    }
                }
                if (!edge && comp.size() <= PONDS) plan.ponds.addAll(comp);
            }
    }

    /**
     * CITY-35 (v41): where what the town built has its slopes run out and its faces walled - within its radius as before the uneven
     * edge (the main street runs on through a bay of it: its raised side stood in open earth there), and out to a bulge's crest.
     * Before v41 within the edge.
     */
    private boolean worked(int x, int z) {
        // Once main street construction is over, max(radius,edge) is the union of
        // the ordinary disc and the lobed town. Keep the exact hypot boundary.
        return p.version >= 41 && Math.hypot(x - cx, z - cz) <= p.radius || inside(x, z);
    }

    // After laying the main street, the region, axis and outline never change.
    // Do not quantize the fractional coordinates used while tracing streets.
    private byte[] outline;
    private int outlineHalf;

    private boolean inside(int x, int z) {
        if (laying == 0 || p.radius > 1024) return inside((double) x, z);
        if (outline == null) {
            outlineHalf = p.radius + Math.max(TOWN_EDGE_OUT_MAX, (int) Math.ceil(p.radius * EDGE_OUT)) + 2;
            int n = 2 * outlineHalf + 1;
            outline = new byte[n * n];
        }
        int n = 2 * outlineHalf + 1, i = x - cx + outlineHalf, j = z - cz + outlineHalf;
        if (i < 0 || j < 0 || i >= n || j >= n) return inside((double) x, z);
        int k = i * n + j;
        if (outline[k] == 0) outline[k] = (byte)(inside((double) x, z) ? 1 : -1);
        return outline[k] > 0;
    }

    private boolean inside(double x, double z) {
        // Regional outlines retain half the radius, legacy lobes three quarters.
        double dx=x-cx, dz=z-cz;
        if (dx*dx+dz*dz < (plan.region == null || p.capital ? 0.55 : 0.24)*p.radius*p.radius) return true;
        if (laying == 0) return Math.hypot(x - cx, z - cz) <= p.radius + (hasRoad ? ENTRY_SLACK : 0);   // the main street: from the edge, out to the road
        return Math.hypot(x - cx, z - cz) <= edge(x, z);
    }

    /**
     * CITY-34 (user 11-12 "现在看地图城市是很明显的规整圆形 ... 首都最明显"): how far out the town goes toward (x, z). The capital's
     * avenues all ran to its radius and its outer rings closed round it: a disc on the map. Its edge comes in lobes - bulges and bays
     * round it (waves 3, 4, 5 and 7 times round, phases by the town's seed), EDGE_DEPTH of the radius from crest to bay, a crest
     * EDGE_OUT beyond the radius - so the avenues and the grid's blocks beyond the rings ({@link #innerRings}) end at different
     * reaches. A market town keeps its radius (its streets grow on their own and already end unevenly).
     */
    private double edge(double x, double z) {
        if (!lobed()) return p.radius;
        if (lobes == null) lobes = lobes(p, seed);
        double old = edge(p, lobes, axis, x - cx, z - cz);
        return plan.region == null || p.capital ? old : plan.region.radius(x - cx, z - cz, axis, old);
    }

    /** CITY-34: the capital's edge toward (x, z), as its planner draws it (the checks measure the town against it). */
    public static double edge(CityParams p, long seed, int cx, int cz, double entry, double x, double z) {
        if (!lobed(p)) return p.radius;
        return edge(p, lobes(p, seed), entry, x - cx, z - cz);
    }

    /** {weight, phase, waves round} per wave of the town's edge (the capital's EDGE_WAVES, a market town's TOWN_EDGE_WAVES). */
    private static double[] lobes(CityParams p, long seed) {
        int[] waves = p.capital ? EDGE_WAVES : TOWN_EDGE_WAVES;
        java.util.Random r = new java.util.Random(seed ^ 0xED6EL);
        double[] lobes = new double[waves.length * 3];
        for (int i = 0; i < waves.length; i++) { lobes[3 * i] = (0.6 + 0.8 * r.nextDouble()) / waves[i]; lobes[3 * i + 1] = r.nextDouble() * 2 * Math.PI; lobes[3 * i + 2] = waves[i]; }
        double sum = 0;
        for (int i = 0; i < waves.length; i++) sum += lobes[3 * i];
        for (int i = 0; i < waves.length; i++) lobes[3 * i] /= sum;
        return lobes;
    }

    private static double edge(CityParams p, double[] lobes, double axis, double dx, double dz) {
        double a = Math.atan2(dz, dx), w = 0;
        for (int i = 0; i < lobes.length; i += 3) w += lobes[i] * Math.cos(lobes[i + 2] * a + lobes[i + 1]);
        if (p.version >= 41 && !Double.isNaN(axis)) {
            // CITY-35: a town grows out along its road first (ribbon building; the bays between fill last): the main street's two
            // ends are crests, AXIS_REACH blocks either side of it at the edge
            double half = AXIS_REACH / (double) p.radius;
            for (int side = 0; side < 2; side++) {
                double end = side == 0 ? axis : axis + Math.PI;
                double d = Math.abs(Math.IEEEremainder(a - end, 2 * Math.PI));
                if (d < half) w = Math.max(w, 1 - 2 * (d / half) * (d / half));
            }
        }
        double depth = p.capital ? EDGE_DEPTH : Math.min(TOWN_EDGE_DEPTH, (double) TOWN_EDGE_DEPTH_MAX / p.radius), out = p.capital ? EDGE_OUT : Math.min(TOWN_EDGE_OUT, (double) TOWN_EDGE_OUT_MAX / p.radius);
        return p.radius * (1 + out - depth * (0.5 - 0.5 * w));   // w in -1..1: a bulge's crest `out` beyond the radius
    }

    /** CITY-35: a market town's edge (v41): how deep its bays go, how far its bulges reach beyond the radius (shares of it). */
    static final double TOWN_EDGE_DEPTH = 0.25, TOWN_EDGE_OUT = 0.10;
    static final int TOWN_EDGE_OUT_MAX = 12, TOWN_EDGE_DEPTH_MAX = 30;
    /** CITY-35: a market town's edge waves round it: fewer and longer than the capital's (a few broad lobes, not a scalloped disc). */
    static final int[] TOWN_EDGE_WAVES = {2, 3, 5};
    /** CITY-35: how far either side of the main street its crest runs at the edge (blocks). */
    static final int AXIS_REACH = 36;
    /** CITY-35: the main street's direction from the centre (its way in), NaN before run. */
    private double axis = Double.NaN;

    /** CITY-34: the waves of the capital's edge round it, and how deep its bays go (a share of the radius). */
    static final int[] EDGE_WAVES = {3, 4, 5, 7};
    static final double EDGE_DEPTH = 0.16;
    /**
     * CITY-34: how far a bulge's crest goes beyond the radius - a little (6 at the capital's 300): the fields round the town
     * (CityFarms, from 5 off the last block out to the radius + CityFarms.OUT) keep their room within the ground the town reads
     * (CityHeights.span: the radius + 30). The larger capital (CAPITAL_RADIUS 300) has its houses for the bays (CITY-24's 650 and
     * more: about 820 on the checks' ground).
     */
    static final double EDGE_OUT = 0.02;
    private double[] lobes;

    /** CITY-34: the capital planned with its lobed edge (v40). */
    private boolean lobed() {
        return lobed(p);
    }

    private static boolean lobed(CityParams p) {
        return (p.capital ? p.version >= 40 : p.version >= 41) && !p.mut(CityParams.MUT_ROUND_EDGE);   // CITY-35: every town from v41
    }

    /**
     * CITY-34 (user 11-12, the lobed capital still read round: "感觉还是有很明显的圆 要么内圈是圆的 然后外圈开始方正或者不规则"): the
     * rings stay round, and only round the old town - out to INNER_REACH; beyond them the town grows as a market town's
     * grid does (side streets off the main street, cross streets closing the blocks, a ring of blocks more outward: comb, rings),
     * the avenues running on through it to the lobed edge - a round core, square blocks and an uneven edge round it, as Barcelona's
     * Eixample round its old town. No limit for a capital planned before v40.
     */
    private double innerRings() {
        return lobed() ? INNER_REACH : Double.MAX_VALUE;
    }

    /** CITY-24b: the streets laid midway between two avenues (CITY-34: a grid grows off them too). */
    private final List<CityPlan.Street> midStreets = new ArrayList<>();

    /**
     * CITY-34: how far out the capital's rings go: three round the square (148 out), half the radius of 300. Blocks, not a share of
     * the radius: a capital sited at 260 before (its radius saved) and begun after keeps three rings (567 houses on the checks'
     * ground; 741 had it been begun as v39).
     */
    static final int INNER_REACH = 150;

    /** 0 while the main street is grown and laid (it may reach out to the road's end), 1 after. */
    private int laying;

    /**
     * CITY-46 (v51): ground a lot may not take: wet, or a bridge's deck over the water (wet() lets a street over it; a span whose
     * street was laid short of it left its deck behind, and a warehouse beside it stood over mc-river-hills' creek).
     */
    private boolean lotWet(int x, int z) {
        return wet(x, z) || (p.version >= 51 && !spanDeck.isEmpty() && spanDeck.contains(CityPlan.cell(x, z)) && t.wet(x, z));
    }

    private boolean wet(int x, int z) {
        if (!fortZone.isEmpty() && fortZone.contains(CityPlan.cell(x, z))) return true;   // CITY-11: the fort ruin's ground is not the town's
        if (!monumentZone.isEmpty() && monumentZone.contains(CityPlan.cell(x, z))) return true;   // CITY-24: nor the landmark's
        if (!stationZone.isEmpty() && stationZone.contains(CityPlan.cell(x, z))) return true;   // CITY-17: nor the station's
        if (!freightZone.isEmpty() && freightZone.contains(CityPlan.cell(x, z))) return true;   // CITY-28: nor its freight junction's
        if (!airportZone.isEmpty() && airportZone.contains(CityPlan.cell(x, z))) return true;   // CITY-21: nor the airport's (CITY-21 §11: not even a bridge's deck)
        if (!spanDeck.isEmpty() && spanDeck.contains(CityPlan.cell(x, z))) return false;   // CITY-8: a bridge's deck (its parapets stay water)
        if (!plan.ponds.isEmpty() && plan.ponds.contains(CityPlan.cell(x, z))) return (t.blocked(x, z) && !p.mut(CityParams.MUT_IGNORE_BLOCKED)) || (reserved.contains(CityPlan.cell(x, z)) && !nearQuay);
        return t.wet(x, z) || (t.blocked(x, z) && !p.mut(CityParams.MUT_IGNORE_BLOCKED)) || (reserved.contains(CityPlan.cell(x, z)) && !nearQuay);
    }

    // ------------------------------------------------------------------ streets

    /** Grows from the edge toward the centre, then on out the other side; each 3-block step takes the heading that climbs least. */
    private CityPlan.Street mainStreet(double entry) {
        double ex = hasRoad ? roadX : cx + Math.cos(entry) * (p.radius - 2), ez = hasRoad ? roadZ : cz + Math.sin(entry) * (p.radius - 2);
        for (int k = 0; k < p.radius && (wet((int) ex, (int) ez)); k++) { ex -= Math.cos(entry); ez -= Math.sin(entry); }
        if (wet((int) ex, (int) ez) || wet(cx, cz)) return null;
        if (etoile()) {                                          // CITY-24: the capital's straight axis through its square
            CityPlan.Street axis = axisStreet(ex, ez, entry);
            if (axis != null) return axis;
            plan.log.add("square: no straight axis through the centre, the main street grown as in any town");
        }
        List<double[]> in = growEntry(ex, ez, entry + Math.PI, cx, cz);
        if (in.isEmpty() || Math.hypot(in.get(in.size() - 1)[0] - cx, in.get(in.size() - 1)[1] - cz) > 6) {
            double[] e = in.isEmpty() ? new double[]{ex, ez} : in.get(in.size() - 1);
            plan.log.add("main street from " + (int) ex + "," + (int) ez + " stopped at " + (int) e[0] + "," + (int) e[1] + " after " + in.size() + " steps, " + (int) Math.hypot(e[0] - cx, e[1] - cz) + " short of the centre");
            return null;
        }
        double[] last = in.get(in.size() - 1);
        double heading = entry + Math.PI, ogx = Double.NaN, ogz = Double.NaN;
        double[] gr = riverTown ? wgrad(last[0], last[1]) : null;
        if (gr != null && wd(last[0], last[1]) < 0.6 * p.radius) {
            // CITY-8 river town: from the square on down to the river and over it (a winding street kept to the slope and ran
            // along the valley side instead)
            heading = Math.atan2(-gr[1], -gr[0]);
            ogx = last[0] - gr[0] * (p.radius - 8);
            ogz = last[1] - gr[1] * (p.radius - 8);
        }
        List<double[]> out = grow(last[0], last[1], heading, ogx, ogz, p.radius / 3 + 2, null);
        List<double[]> pts = new ArrayList<>(in);
        for (int k = 1; k < out.size(); k++) pts.add(out.get(k));
        return street(0, pts, hasRoad ? roadY : Double.NaN);
    }

    private List<double[]> growEntry(double x,double z,double heading,int gx,int gz) {
        int steps=p.radius<CityParams.TOWN_RADIUS ? 120 : p.radius/2+32;
        // The normal first 3-block step checks a 5-block disc, including the road
        // behind the gate. Walk straight to the first clear disc, checking every
        // cross-section. No part of this approach may enter a blocked column.
        if(p.version>=57 && p.trunkEntrance && hasRoad && !clear(x,z)) {
            double dx=Math.cos(heading),dz=Math.sin(heading);
            for(int i=0;i<=dry()+2;i++) {
                double qx=x+dx*i,qz=z+dz*i;
                if(!inside(qx,qz) || wetAcross(qx,qz,dx,dz,dry())) break;
                if(!clear(qx,qz)) continue;
                var in=grow(qx,qz,heading,gx,gz,steps,null);
                in.add(0,new double[]{x,z});
                return in;
            }
        }
        return grow(x,z,heading,gx,gz,steps,null);
    }

    /**
     * Prototype grow_branch: steps of 3 blocks, five headings round the current one, the cheapest (climb, turn, pull toward the
     * goal when there is one, a little noise); stops at water, the city edge, or a street already laid (joined).
     */
    /** CITY-21 §11: steps a street with a goal may go without coming nearer before it makes straight for it. */
    static final int STALL = 6;

    private List<double[]> grow(double x, double z, double heading, double gx, double gz, int steps, LongPredicate avoid) {
        if (p.grid && !p.mut(CityParams.MUT_ORGANIC) && !riverTown) return growGrid(x, z, heading, gx, gz, steps, avoid);
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{x, z});
        double ang = heading, turn = 0.35;
        // CITY-21 §11 (vanilla plains capital, seed 20261104 at -8856,-9800: its centre on a knoll, a 9-block rise on the way in): with a
        // goal, a street that comes no nearer for STALL steps stops weighing the climb and makes for the goal (it had followed the
        // contour round the knoll until its steps ran out, 15 short); the street's profile and laying take the climb
        double nearest = Double.isNaN(gx) ? 0 : Math.hypot(x - gx, z - gz);
        int stall = 0;
        for (int k = 0; k < steps; k++) {
            if (!Double.isNaN(gx) && Math.hypot(x - gx, z - gz) < 4) { pts.add(new double[]{gx, gz}); break; }
            // CITY-35 (v41): a street with no goal ends where it meets the town's edge - it turned along it and drew the edge on the
            // map (a river town's arcs round its rim)
            if (p.version >= 41 && Double.isNaN(gx) && !inside(x + Math.cos(ang) * 3, z + Math.sin(ang) * 3)) break;
            double best = Double.MAX_VALUE, ba = 0, bx = 0, bz = 0;
            boolean aheadWet = false, direct = stall >= STALL;
            // the usual five headings; when all of them are blocked (water, someone's house), wider turns to steer round it
            for (double d : new double[]{-turn, -turn / 2, 0, turn / 2, turn, -0.8, 0.8, -1.2, 1.2}) {
                if (Math.abs(d) > turn && best < Double.MAX_VALUE) break;
                double a = ang + d, nx = x + Math.cos(a) * 3, nz = z + Math.sin(a) * 3;
                if (!inside(nx, nz)) continue;
                if (!clear(nx, nz)) { if (d == 0) aheadWet = true; continue; }
                double climb = Math.abs(g((int) Math.floor(nx), (int) Math.floor(nz)) - g((int) Math.floor(x), (int) Math.floor(z))) / 3.0;
                double cost = (direct ? 0 : climb * 3) + Math.abs(d) * 0.8 + rng.nextDouble() * 0.15;
                if (!Double.isNaN(gx)) { double want = Math.atan2(gz - nz, gx - nx); cost += Math.abs(Math.atan2(Math.sin(want - a), Math.cos(want - a))) * 1.2; }
                if (cost < best) { best = cost; ba = a; bx = nx; bz = nz; }
            }
            // CITY-8 river towns: the river straight ahead and the goal (or nothing) beyond it: a bridge square to the nearest axis,
            // the street goes on from the far bank (it used to turn and run along the water instead)
            if (riverTown && aheadWet && (Double.isNaN(gx) || across(x, z, gx, gz))) {
                double q = Math.PI / 2, sa = Math.round(ang / q) * q;
                double[] land = Math.abs(Math.atan2(Math.sin(sa - ang), Math.cos(sa - ang))) < 0.6 ? span(x, z, sa) : null;
                if (land != null) {
                    double sx0 = x, sz0 = z;
                    int hops = (int) Math.ceil(Math.hypot(land[0] - x, land[1] - z) / 3.0);
                    for (int s = 1; s <= hops; s++) pts.add(new double[]{sx0 + (land[0] - sx0) * s / hops, sz0 + (land[1] - sz0) * s / hops});
                    x = land[0]; z = land[1]; ang = sa;
                    continue;
                }
            }
            if (best == Double.MAX_VALUE) break;
            ang = ba; x = bx; z = bz;
            pts.add(new double[]{x, z});
            if (!Double.isNaN(gx)) {
                double dg = Math.hypot(x - gx, z - gz);
                if (dg < nearest - 1) { nearest = dg; stall = 0; } else stall++;
            }
            if (avoid != null && k > 2 && avoid.test(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;
        }
        return pts;
    }

    /**
     * CITY-7 (user 11-03 "不够像一个城市"): streets run north-south or east-west. Lots are compass-square, so on a slanting or
     * winding street they stepped into each other and the street walls stayed mostly open (frontage 30 %); on a grid they stand
     * wall to wall. A street with a goal turns a right angle toward it (at most once every few steps, no staircase); without one
     * it runs straight until water, the edge or another street.
     */
    private List<double[]> growGrid(double x, double z, double heading, double gx, double gz, int steps, LongPredicate avoid) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{x, z});
        double q = Math.PI / 2, ang = Math.round(heading / q) * q;
        boolean goal = !Double.isNaN(gx);
        int straight = 0;
        for (int k = 0; k < steps; k++) {
            if (goal && Math.hypot(x - gx, z - gz) < 4) { pts.add(new double[]{gx, gz}); break; }
            double best = Double.MAX_VALUE, ba = 0, bx = 0, bz = 0;
            double[] turns = goal && straight >= 3 ? new double[]{0, q, -q} : new double[]{0};
            for (double d : turns) {
                double a = ang + d, nx = x + Math.round(Math.cos(a)) * 3, nz = z + Math.round(Math.sin(a)) * 3;
                if (!inside(nx, nz) || !clear(nx, nz)) continue;
                double cost = Math.abs(d) * 0.8;
                if (goal) {
                    // remaining Manhattan distance: turning pays only when the goal lies more to the side than ahead
                    double ahead = (gx - nx) * Math.round(Math.cos(a)) + (gz - nz) * Math.round(Math.sin(a));
                    double side = Math.abs((gx - nx) * Math.round(Math.sin(a)) - (gz - nz) * Math.round(Math.cos(a)));
                    cost += (ahead < 0 ? 4 : 0) + (ahead < 3 && side > 3 ? 2 : 0);
                }
                if (cost < best) { best = cost; ba = a; bx = nx; bz = nz; }
            }
            if (best == Double.MAX_VALUE) {
                // CITY-8: water ahead (a river, an inlet): a bridge to dry ground within reach, the street goes on beyond it
                double[] land = span(x, z, ang);
                if (land == null) break;
                double sx0 = x, sz0 = z;
                int hops = (int) Math.ceil(Math.hypot(land[0] - x, land[1] - z) / 3.0);
                for (int s = 1; s <= hops; s++) pts.add(new double[]{sx0 + (land[0] - sx0) * s / hops, sz0 + (land[1] - sz0) * s / hops});
                x = land[0]; z = land[1];
                straight = 0;
                continue;
            }
            straight = ba == ang ? straight + 1 : 0;
            ang = ba; x = bx; z = bz;
            pts.add(new double[]{x, z});
            if (avoid != null && k > 2 && avoid.test(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;
        }
        return pts;
    }

    /** Smooths the polyline (Chaikin), samples it every block and gives it a grade-held profile; null when too short. */
    private CityPlan.Street street(int kind, List<double[]> raw, double pinStart) {
        if (raw.size() < 3) return null;
        List<double[]> s = raw;
        for (int pass = 0; pass < 3; pass++) {
            List<double[]> o = new ArrayList<>();
            o.add(s.get(0));
            for (int i = 0; i + 1 < s.size(); i++) {
                double[] a = s.get(i), b = s.get(i + 1);
                o.add(new double[]{a[0] * .75 + b[0] * .25, a[1] * .75 + b[1] * .25});
                o.add(new double[]{a[0] * .25 + b[0] * .75, a[1] * .25 + b[1] * .75});
            }
            o.add(s.get(s.size() - 1));
            s = o;
        }
        List<double[]> pts = new ArrayList<>();
        pts.add(s.get(0));
        double carry = 0;
        for (int i = 0; i + 1 < s.size(); i++) {
            double[] a = s.get(i), b = s.get(i + 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]), at = 1 - carry;
            while (at <= len) { double f = at / len; pts.add(new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f}); at += 1; }
            carry = len - (at - 1);
        }
        int n = pts.size();
        if (n < 12) return null;
        double[] x = new double[n], z = new double[n], dx = new double[n], dz = new double[n];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i)[0]; z[i] = pts.get(i)[1]; }
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 2), b = Math.min(n - 1, i + 2);
            double l = Math.hypot(x[b] - x[a], z[b] - z[a]);
            dx[i] = l < 1e-9 ? 1 : (x[b] - x[a]) / l;
            dz[i] = l < 1e-9 ? 0 : (z[b] - z[a]) / l;
        }
        int[] level = profile(x, z, pinStart);
        // a street that would stand far above or below the ground (a cliff, a gorge), or whose width would reach the water, ends
        // before it
        int w = dry();                                       // CITY-32: the main street's extra width narrows by the water instead
        for (int i = 0; i < n; i++)
            if (Math.abs(level[i] - g((int) Math.round(x[i]), (int) Math.round(z[i]))) > p.streetCut || wetAcross(x[i], z[i], dx[i], dz[i], w)) {
                if (i < 12) return null;
                return street(kind, cut(x, z, i), level, pinStart, kind);
            }
        return new CityPlan.Street(kind, x, z, dx, dz, level);
    }

    /**
     * The half width of a street that must be dry: its carriageway and pavements (9 + 1 + 1: 5). CITY-46 (v51): the carriageway alone
     * (11: 5 still) - the wider pavements narrow by the water as the main street's extra width does (CITY-32), and the town by the
     * water lies as before (the river town's main street from a road ending by the river was not laid at all with 7).
     */
    private int dry() {
        return p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) ? p.streetHalf : p.streetHalf + p.pavement;
    }

    /** The street's whole width round (x, z) is dry and free (no water, no blocked column). */
    private boolean clear(double x, double z) {
        int r = dry();
        for (int i = -r; i <= r; i++)
            for (int j = -r; j <= r; j++) {
                if (i * i + j * j > r * r) continue;
                int qx = (int) Math.round(x + i), qz = (int) Math.round(z + j);
                if (inside(qx, qz) && wet(qx, qz)) return false;
            }
        return true;
    }

    private boolean wetAcross(double x, double z, double dx, double dz, int w) {
        for (int k = -w * 2; k <= w * 2; k++) {
            int cx2 = (int) Math.round(x - dz * k / 2.0), cz2 = (int) Math.round(z + dx * k / 2.0);
            if (inside(cx2, cz2) && wet(cx2, cz2)) return true;
        }
        return false;
    }

    private static List<double[]> cut(double[] x, double[] z, int n) {
        List<double[]> o = new ArrayList<>();
        for (int i = 0; i < n; i++) o.add(new double[]{x[i], z[i]});
        return o;
    }

    private CityPlan.Street street(int kind, List<double[]> pts, int[] levels, double pinStart, int unused) {
        int n = pts.size();
        double[] x = new double[n], z = new double[n], dx = new double[n], dz = new double[n];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i)[0]; z[i] = pts.get(i)[1]; }
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 2), b = Math.min(n - 1, i + 2);
            double l = Math.hypot(x[b] - x[a], z[b] - z[a]);
            dx[i] = l < 1e-9 ? 1 : (x[b] - x[a]) / l;
            dz[i] = l < 1e-9 ? 0 : (z[b] - z[a]) / l;
        }
        int[] level = java.util.Arrays.copyOf(levels, n);
        return new CityPlan.Street(kind, x, z, dx, dz, level);
    }

    /** Prototype profile: ground along the centreline, smoothed, held to the grade both ways; one block in four at most. */
    private int[] profile(double[] x, double[] z, double pinStart) {
        int n = x.length, smooth = 6;
        double[] gr = new double[n], s = new double[n];
        for (int i = 0; i < n; i++) gr[i] = Math.max(g((int) Math.round(x[i]), (int) Math.round(z[i])), sea + 1);
        for (int i = 0; i < n; i++) {
            double sum = 0; int c = 0;
            for (int k = Math.max(0, i - smooth); k <= Math.min(n - 1, i + smooth); k++) { sum += gr[k]; c++; }
            s[i] = sum / c;
        }
        // Smooth the approach toward the reserved bridge height. A moving average alone
        // pulls the deck into the river where both banks are low.
        if (p.version >= 55 && !spanLevel.isEmpty()) {
            for (int step = -1; step <= 1; step += 2) {
                double ramp = Double.NEGATIVE_INFINITY;
                for (int i = step > 0 ? 0 : n - 1; i >= 0 && i < n; i += step) {
                    int qx = (int) Math.round(x[i]), qz = (int) Math.round(z[i]);
                    if (t.channel(qx, qz) && spanLevel.containsKey(CityPlan.cell(qx, qz)))
                        ramp = Math.max(ramp, t.water(qx, qz) + DECK);
                    s[i] = Math.max(s[i], ramp);
                    ramp -= grade;
                }
            }
        }
        if (!Double.isNaN(pinStart)) s[0] = pinStart;
        if (!p.mut(CityParams.MUT_NO_GRADE))
            for (int pass = 0; pass < 3; pass++) {
                for (int i = 1; i < n; i++) s[i] = Math.min(Math.max(s[i], s[i - 1] - grade), s[i - 1] + grade);
                for (int i = n - 2; i >= 0; i--) s[i] = Math.min(Math.max(s[i], s[i + 1] - grade), s[i + 1] + grade);
                if (!Double.isNaN(pinStart)) { s[0] = pinStart; for (int i = 1; i < n; i++) s[i] = Math.min(Math.max(s[i], s[i - 1] - grade), s[i - 1] + grade); }
            }
        else for (int i = 0; i < n; i++) s[i] = gr[i];
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = (int) Math.floor(s[i] + 0.5);
        return out;
    }

    /** A side street off the main street at sample i on side s, pinned to the main street's level where it leaves it. */
    private CityPlan.Street branch(CityPlan.Street main, int i, int s, int hw) {
        double nx = -main.dz[i] * s, nz = main.dx[i] * s;
        double heading = Math.atan2(nz, nx) + (p.grid && !p.mut(CityParams.MUT_ORGANIC) && !riverTown ? 0 : (rng.nextDouble() - 0.5) * (riverTown ? 0.3 : 0.9));   // organic: up to about 25 degrees off square
        return branch(main, i, s, hw, heading, p.branchSteps * p.radius / 90);   // CITY-8: longer in a larger town
    }

    /** A street off another at sample i on side s, growing on at {@code heading} for up to {@code steps} steps of 3. */
    private CityPlan.Street branch(CityPlan.Street main, int i, int s, int hw, double heading, int steps) {
        double nx = -main.dz[i] * s, nz = main.dx[i] * s, off = half(main, hw) + p.pavement;
        double x = main.x[i] + nx * off, z = main.z[i] + nz * off;
        if (!inside(x, z) || wet((int) Math.round(x), (int) Math.round(z))) return null;
        List<double[]> raw = new ArrayList<>();
        raw.add(new double[]{main.x[i], main.z[i]});
        LongPredicate avoid = streetLevels::containsKey;
        for (double[] q : grow(x, z, heading, Double.NaN, Double.NaN, steps, avoid)) raw.add(q);
        if (raw.size() < 6) return null;
        CityPlan.Street st = street(1, raw, main.level[i]);
        return st == null ? null : clip(st, hw);
    }

    /** From the far end of side street a toward the far end of b (it joins b where it meets it), held to the grade from a's level. */
    private CityPlan.Street crossStreet(CityPlan.Street a, CityPlan.Street b, int hw) {
        int ia = a.n() - 1, ib = b.n() - 1;
        double gap = Math.hypot(a.x[ia] - b.x[ib], a.z[ia] - b.z[ib]);
        if (gap < 3 * (hw + p.pavement) || gap > p.branchEvery * 2.5) return null;
        // Growth only queries membership and never lays pavement. Exclude this short tail
        // instead of copying every street already in the city for each candidate.
        Set<Long> tail = new HashSet<>();
        for (int k = Math.max(0, ia - 3 * (hw + p.pavement)); k <= ia; k++) tail.add(CityPlan.cell((int) Math.round(a.x[k]), (int) Math.round(a.z[k])));
        LongPredicate avoid = c -> streetLevels.containsKey(c) && !tail.contains(c);
        List<double[]> raw = grow(a.x[ia], a.z[ia], Math.atan2(b.z[ib] - a.z[ia], b.x[ib] - a.x[ia]), b.x[ib], b.z[ib], (int) (gap / 3) + 6, avoid);
        if (raw.size() < 5) return null;
        CityPlan.Street st = street(1, raw, a.level[ia]);
        return st == null ? null : clip(st, hw);
    }

    /**
     * A side street that runs into a street already laid at a height more than one block off would leave a pocket at its own
     * height: it ends before it. Its first samples (where it leaves the main street, pinned to its level) do not count.
     */
    private CityPlan.Street clip(CityPlan.Street st, int hw) {
        return clip(st, hw, false);
    }

    /**
     * {@code gap}: a gap street's (CITY-39). CITY-46 (v51): by its carriageway's half (5, as the whole street's was): its pavements
     * meeting a quay street below cut it there (the mc-river-hills gap streets ended at their bridges' heads, a patch of 997
     * columns left with no street). Not every street's: mc-hills' side streets ran on into streets they could not meet (32 -> 20).
     */
    private CityPlan.Street clip(CityPlan.Street st, int hw, boolean gap) {
        int w = hw + (gap && p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) ? 0 : p.pavement), start = w + 3;
        for (int i = start; i < st.n(); i++) {
            for (int k = -w * 2; k <= w * 2; k++) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * k / 2.0), z = (int) Math.round(st.z[i] + st.dx[i] * k / 2.0);
                Integer had = streetLevels.get(CityPlan.cell(x, z));
                if (had == null) continue;
                if (Math.abs(had - st.level[i]) > 1) {
                    int end = i - w - 2;
                    if (end < 12) return null;
                    return new CityPlan.Street(st.kind, java.util.Arrays.copyOf(st.x, end), java.util.Arrays.copyOf(st.z, end), java.util.Arrays.copyOf(st.dx, end), java.util.Arrays.copyOf(st.dz, end), java.util.Arrays.copyOf(st.level, end));
                }
            }
        }
        return st;
    }

    /** The cells the last {@link #lay} paved (not the junction cells it found paved). */
    private Set<Long> lastLaid = new HashSet<>();

    private static final int[][] ROAD_NEIGHBOURS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Prototype lay_street: carriageway, kerb, pavement; levels the cells, clears above, fills below (masonry faces). */
    private boolean lay(CityPlan.Street street, int hw) {
        hw = half(street, hw);                                   // CITY-32: the main street wider
        CityPlan.Street st = street;
        // cell -> {2 * least |lateral|, level}; the level is the average of every sample covering the cell, weighted toward the
        // nearest: on a bend the cells inside the curve see samples far apart along the street, and the nearest alone jumped
        CityRoadCells cells = roadCells;
        cells.reset();
        int w = hw + p.pavement;
        // cross-sections every half block along the street (whole-block ones left the edge cells of slanted stretches out, and a
        // later street filled them at its own height)
        // CITY-46 (v51): every quarter block (the wider streets' cross-sections fanned apart round a sharp turn: the outer corner's
        // cells lay alone and were dropped, the carriageway narrower there)
        int sub = p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) ? 4 : 2;
        Runnable roadCheckpoint = CityPlan.WORKER.get();
        for (int i2 = 0; i2 < sub * st.n() - (sub - 1); i2++) {
            if (roadCheckpoint != null && (i2 & 63) == 0) roadCheckpoint.run();
            int i = i2 / sub, j = Math.min(st.n() - 1, i + 1);
            double f = (i2 % sub) / (double) sub;
            double sx = st.x[i] + (st.x[j] - st.x[i]) * f, sz = st.z[i] + (st.z[j] - st.z[i]) * f;
            double ddx = st.dx[i] + (st.dx[j] - st.dx[i]) * f, ddz = st.dz[i] + (st.dz[j] - st.dz[i]) * f, dl = Math.hypot(ddx, ddz);
            double nx = -ddz / dl, nz = ddx / dl, lev = st.level[i] + (st.level[j] - st.level[i]) * f;
            for (int k = -w * 2; k <= w * 2; k++) {
                double l = k / 2.0;
                int x = (int) Math.round(sx + nx * l), z = (int) Math.round(sz + nz * l);
                if (!inside(x, z) || wet(x, z)) continue;
                // CITY-32: the main street's extra width keeps off the water's edge (a cell beside the river paved under its surface)
                if (Math.abs(l) > dry() && (wet(x + 1, z) || wet(x - 1, z) || wet(x, z + 1) || wet(x, z - 1))) continue;
                long c = CityPlan.cell(x, z);
                if (lots.contains(c)) continue;
                cells.sample(c, Math.abs(k), lev, 1 / Math.pow(1 + Math.abs(l), 2));
            }
        }
        cells.finishSamples();
        for (int id = 0; id < cells.size(); id++) {
            Integer had = streetLevels.get(cells.key(id));
            cells.level[id] = had != null ? had : cells.average(id);
        }
        // A lone cell at a clipped end with no neighbour in either street is left out.
        for (int pos = 0; pos < cells.size(); pos++) {
            int id = cells.order[pos];
            long c = cells.key(id);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean connected = false;
            for (int[] d : ROAD_NEIGHBOURS) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                if (cells.find(m) >= 0 || streetLevels.containsKey(m)) { connected = true; break; }
            }
            cells.live[id] = connected;
        }
        if (!p.mut(CityParams.MUT_ROUGH_JOINS)) ramped += rampJoins(cells);
        if (p.version >= 55 && !spanLevel.isEmpty()) deckApproaches(cells);
        // Flood from joining cells in the original order. The first street
        // starts at the first sample, or the first surviving key if clipped.
        int first = -1;
        for (int pos = 0; pos < cells.size(); pos++) {
            int id = cells.order[pos];
            if (!cells.live[id]) continue;
            if (first < 0) first = id;
            long c = cells.key(id);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = cells.level[id];
            boolean seed = plan.street.isEmpty() && c == CityPlan.cell((int) Math.round(st.x[0]), (int) Math.round(st.z[0]));
            Integer self = streetLevels.get(c);
            if (self != null && Math.abs(self - lev) <= 1) seed = true;
            for (int[] d : ROAD_NEIGHBOURS) {
                Integer m = streetLevels.get(CityPlan.cell(x + d[0], z + d[1]));
                if (m != null && Math.abs(m - lev) <= 1) seed = true;
            }
            if (seed) { cells.reached[id] = true; cells.push(id); }
        }
        if (plan.street.isEmpty() && cells.empty() && first >= 0) {
            cells.reached[first] = true;
            cells.push(first);
        }
        int reached = 0;
        while (!cells.empty()) {
            if ((reached++ & 2047) == 0) CityPlan.checkpoint();
            int id = cells.pop();
            long c = cells.key(id);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = cells.level[id];
            for (int[] d : ROAD_NEIGHBOURS) {
                int m = cells.find(CityPlan.cell(x + d[0], z + d[1]));
                if (m >= 0 && !cells.reached[m] && Math.abs(cells.level[m] - lev) <= 1) {
                    cells.reached[m] = true;
                    cells.push(m);
                }
            }
        }
        System.arraycopy(cells.reached, 0, cells.live, 0, cells.size());
        // the street's record ends where its centre stops being paved by it or by a street it joins
        int end = st.n();
        for (int i = 0; i < st.n(); i++) {
            long c = CityPlan.cell((int) Math.round(st.x[i]), (int) Math.round(st.z[i]));
            if (cells.find(c) < 0 && !streetLevels.containsKey(c)) { end = i; break; }
        }
        if (end < 12 || reached < 4 * (2 * hw + 1)) return false;    // nothing worth a street joins
        if (end < st.n()) {
            st = new CityPlan.Street(st.kind, java.util.Arrays.copyOf(st.x, end), java.util.Arrays.copyOf(st.z, end), java.util.Arrays.copyOf(st.dx, end), java.util.Arrays.copyOf(st.dz, end), java.util.Arrays.copyOf(st.level, end));
            plan.log.add("street cut at sample " + end);
        }
        plan.streets.add(st);
        lastLaid = new HashSet<>();
        for (int pos = 0; pos < cells.size(); pos++) {
            int id = cells.order[pos];
            if (!cells.live[id]) continue;
            long c = cells.key(id);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = cells.level[id];
            double l = cells.lateral(id);
            if (streetLevels.containsKey(c)) continue;   // a junction: the street laid first keeps its cell and level
            lastLaid.add(c);
            int ground = g(x, z);
            int kind = l <= hw ? 0 : 1;
            String blk = kind == 0 ? roadBlock(x, z) : l <= hw + 0.5 ? "minecraft:smooth_stone" : "minecraft:polished_andesite";
            if (p.trunkStreets && kind == 0) {
                // Reuse the street raster, kerbs, lamps and junction heights. No extra terrain pass.
                int chain = (int) Math.round(Math.hypot(x - cx, z - cz));
                if (l < .5 && chain % 12 < 5) blk = "minecraft:white_concrete";
                else if (l > hw - .5) blk = "minecraft:smooth_stone";
            }
            boolean edge = false;
            for (int[] d : ROAD_NEIGHBOURS) if (cells.find(CityPlan.cell(x + d[0], z + d[1])) < 0 && !streetLevels.containsKey(CityPlan.cell(x + d[0], z + d[1]))) edge = true;
            for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, edge ? (y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks") : "minecraft:dirt");
            plan.set(x, lev, z, blk);
            for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
            putStreet(c, lev);
            plan.kinds.putValue(c, kind);
            h.put(c, lev);
            fixed.put(c, lev);
            taken.add(c);
        }
        // a rise of one block between neighbours gets a slab on the lower cell (smooth for wheels and tracks)
        for (int pos = 0; pos < cells.size(); pos++) {
            int id = cells.order[pos];
            if (!cells.live[id]) continue;
            long c = cells.key(id);
            Integer lev = streetLevels.get(c);
            if (lev == null) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : ROAD_NEIGHBOURS) {
                Integer nb = streetLevels.get(CityPlan.cell(x + d[0], z + d[1]));
                if (nb != null && nb == lev + 1) { plan.set(x, lev + 1, z, "minecraft:smooth_stone_slab[type=bottom]"); break; }
            }
        }
        return true;
    }

    private int rampJoins(Map<Long, int[]> map) {
        roadCells.load(map);
        int changed = rampJoins(roadCells);
        int i = 0;
        for (int[] value : map.values()) value[1] = roadCells.level[i++];
        return changed;
    }

    /** Cells of later streets ramped to the streets they meet ({@link #rampJoins}). */
    private int ramped;

    /**
     * CITY-26 (in the game, user 11-05: two streets meeting at different heights, the later one's masonry face and steps standing
     * across half the carriageway: "路面有一半是用不了的"): the cells of the street being laid within reach of a street laid before
     * ramp to its level - at most one block a cell from it (the step slabs make each step half a block), every cell between the
     * two bounds the streets already laid put on it (a cone of one a cell from each of their cells); where those bounds cross (two
     * streets too far apart in height for the room between them) a cell goes between them. Returns the cells changed.
     */
    private int rampJoins(CityRoadCells cells) {
        int[] low = cells.low, high = cells.high;
        for (int pos = 0; pos < cells.size(); pos++) {
            int id = cells.order[pos];
            long c = cells.key(id);
            if (!cells.live[id] || streetLevels.containsKey(c)) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean bound = false;
            for (int[] d : ROAD_NEIGHBOURS) {
                Integer m = streetLevels.get(CityPlan.cell(x + d[0], z + d[1]));
                if (m == null) continue;
                low[id] = Math.max(low[id], m - 1);
                high[id] = Math.min(high[id], m + 1);
                bound = true;
            }
            if (bound) cells.push(id);
        }
        int steps = 0;
        while (!cells.empty()) {
            if ((steps++ & 2047) == 0) CityPlan.checkpoint();
            int id = cells.pop();
            long c = cells.key(id);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : ROAD_NEIGHBOURS) {
                long key = CityPlan.cell(x + d[0], z + d[1]);
                int m = cells.find(key);
                if (m < 0 || streetLevels.containsKey(key)) continue;
                boolean changed = false;
                if (low[id] != Integer.MIN_VALUE && low[id] - 1 > low[m]) { low[m] = low[id] - 1; changed = true; }
                if (high[id] != Integer.MAX_VALUE && high[id] + 1 < high[m]) { high[m] = high[id] + 1; changed = true; }
                if (changed) cells.push(m);
            }
        }
        int n = 0;
        for (int id = 0; id < cells.size(); id++) {
            int old = cells.level[id];
            int lev = low[id] <= high[id] ? Math.max(low[id], Math.min(high[id], old))
                    : Math.max(high[id], Math.min(low[id], old));
            if (lev != old) { cells.level[id] = lev; n++; }
        }
        return n;
    }

    /** CITY-10: the square's paving by the town: a chequer, rings of brick, a compass rose, a herringbone of brick and stone. */
    private String squarePaving(int dx, int dz) {
        int st = p.mut(CityParams.MUT_PLAIN_GROUNDS) ? 0 : squareStyle, ring = Math.max(Math.abs(dx), Math.abs(dz));
        switch (st) {
            case 1: return ring == 0 ? "minecraft:chiseled_stone_bricks" : ring % 2 == 0 ? "minecraft:bricks" : "minecraft:stone_bricks";
            case 2: return ring == 0 ? "minecraft:chiseled_stone_bricks" : dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz) ? "minecraft:polished_andesite" : ring == p.plaza ? "minecraft:stone_bricks" : "minecraft:andesite";
            case 3: return Math.floorMod(dx + 2 * dz, 4) < 2 ? "minecraft:bricks" : "minecraft:stone_bricks";
            default: return ((dx + dz) & 1) == 0 ? "minecraft:stone_bricks" : "minecraft:polished_andesite";
        }
    }

    /** The carriageway's setts by the town (CITY-10): brick klinkers, dark basalt, or andesite and cobbles. */
    private String roadBlock(int x, int z) {
        if (p.trunkStreets) return "minecraft:deepslate_tiles";
        if (roadStyle == 1 && !p.mut(CityParams.MUT_PLAIN_GROUNDS)) return pick(x, z, "minecraft:bricks", "minecraft:bricks", "minecraft:polished_granite", "minecraft:bricks");
        if (roadStyle == 2 && !p.mut(CityParams.MUT_PLAIN_GROUNDS)) return pick(x, z, "minecraft:smooth_basalt", "minecraft:polished_deepslate", "minecraft:smooth_basalt", "minecraft:deepslate_tiles");
        return pick(x, z, "minecraft:andesite", "minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:andesite");
    }

    // ------------------------------------------------------------------ the capital's square (CITY-24)

    /**
     * CITY-24 (user 11-05 "房子数可以更大一点 然后首都带一个中央广场 一个地标 类似于巴黎一样 或者柏林"): the capital's middle is a round
     * square after the Etoile in Paris - ETOILE_R across at most, ETOILE_MIN at least - with its landmark (CityMonuments: the
     * triumphal arch, or the Brandenburg Gate) standing across the main street, which comes in as a straight axis through the
     * square and the landmark's middle opening; the cross avenue leaves it square to the axis, four short diagonals to the first
     * side streets (the star round the square, the grid of side streets every branchEvery from it whole), and the houses round the
     * square face it. With the larger capital (CAPITAL_RADIUS 260, was 230) the town has 820 houses on the checks' gentle ground
     * (530 before).
     */
    static final int ETOILE_R = 32, ETOILE_MIN = 28;
    /** The axis runs straight for this long before the square (from the turn it makes toward the centre), a multiple of 3. */
    static final int AXIS_RUN = 18;
    /** Avenues leave the square every 45 degrees; the ring road round the island is this wide. */
    static final int RING_ROAD = 9;
    /** CITY-24: the capital's outer ring may add this many streets (a town's 16). */
    static final int RING_CAP = 48;
    /** CITY-24: the square as built (radius 0: none), its middle, level and axis; the landmark's design (-1: none). */
    private int sqR, sqX, sqZ, sqLev, sqAx, sqAz, monument = -1;
    private final CityCellSet monumentZone = new CityCellSet();
    /** CITY-24: the avenues out of the square; streets whose lots are turned houses (the diagonal avenues, the ring round the square). */
    private final List<CityPlan.Street> avenues = new ArrayList<>();
    private final Set<CityPlan.Street> turned = new HashSet<>();
    /** CITY-24: the ring along the square's rim (a street record for its lots, not a street of its own: the square is paved). */
    private CityPlan.Street ring;
    /** CITY-24: lots now laid along an avenue or round the square (they take the main street's buildings). */
    private boolean grand;

    private boolean etoile() {
        return p.capital && !p.mut(CityParams.MUT_NO_ETOILE);
    }

    /** The square's reach from the centre (samples of the main street it takes): the plaza's half size, or the round square's radius. */
    private int plazaReach() {
        return sqR > 0 ? sqR : p.plaza;
    }

    /** CITY-24: the square keeps this far from the airport's ground, the station's and a fort's (the houses round it have room). */
    static final int SQUARE_CLEAR = 12;
    /** CITY-24: how far along its axis the square may move off the town's centre to find its ground (the airport's court reaches in). */
    static final int SQUARE_SHIFT = 96;

    /**
     * CITY-24: the capital's main street as a straight axis on the compass through its square: the square's place first - on a compass
     * axis through the centre (the one nearest the way in first), as near the centre along it as its ground allows: a disc of ETOILE_R
     * down to ETOILE_MIN, dry, inside the town with a block's room beyond, SQUARE_CLEAR from the airport's, the station's and a fort's
     * ground, nine tenths within streetCut of its median; then the way from the road's end to a point AXIS_RUN short of the square
     * (grown as any main street) and straight on through the square to the far edge or the first water. Null when no such axis is
     * clear (the main street is then grown as in any town, with the plain square).
     */
    private CityPlan.Street axisStreet(double ex, double ez, double entry) {
        double q = Math.PI / 2, want = entry + Math.PI;
        List<Integer> dirs = new ArrayList<>(List.of(0, 1, 2, 3));
        dirs.sort((d1, d2) -> Double.compare(Math.abs(Math.atan2(Math.sin(want - d1 * q), Math.cos(want - d1 * q))), Math.abs(Math.atan2(Math.sin(want - d2 * q), Math.cos(want - d2 * q)))));
        Set<Long> keep = new HashSet<>();
        for (Set<Long> zone : List.of(airportZone, stationZone, fortZone)) keep.addAll(zone);
        for (int dir : dirs.subList(0, 2)) {                          // the two compass axes nearest the way in (never back out of it)
            int ax = (int) Math.round(Math.cos(dir * q)), az = (int) Math.round(Math.sin(dir * q));
            for (int k = 0; k <= 2 * SQUARE_SHIFT / 6; k++) {
                int s = (k % 2 == 1 ? -1 : 1) * ((k + 1) / 2) * 6;          // 0, -6, 6, -12, 12 ... along the axis
                int sx = cx + ax * s, sz = cz + az * s;
                for (int r = ETOILE_R; r >= ETOILE_MIN; r -= 2) {
                    if (Math.abs(s) + r > p.radius - 40 || !squareGround(sx, sz, r, keep)) continue;
                    CityPlan.Street st = axisThrough(ex, ez, sx, sz, ax, az, r);
                    if (st == null) break;                           // the axis is blocked here: try further along
                    sqX = sx; sqZ = sz; sqR = r;                     // the place (its level once the street is laid over it)
                    plan.log.add("square: at " + s + " along the axis " + ax + "," + az + ", radius " + r);
                    return st;
                }
            }
        }
        return null;
    }

    /** CITY-24: the square's ground at sx, sz of radius r: dry, inside, clear of the zones by SQUARE_CLEAR, nine tenths within streetCut of its median. */
    private boolean squareGround(int sx, int sz, int r, Set<Long> keep) {
        List<Integer> gs = new ArrayList<>();
        int far = r + SQUARE_CLEAR;
        for (int x = sx - far; x <= sx + far; x++)
            for (int z = sz - far; z <= sz + far; z++) {
                double d = Math.hypot(x - sx, z - sz);
                if (d > far + 0.5) continue;
                if (keep.contains(CityPlan.cell(x, z))) return false;
                if (d > r + 0.5) continue;
                if (!inside(x, z) || wet(x, z)) return false;
                gs.add(g(x, z));
            }
        java.util.Collections.sort(gs);
        int med = gs.get(gs.size() / 2), near = 0;
        for (int gv : gs) if (Math.abs(gv - med) <= p.streetCut) near++;
        return near * 10 >= gs.size() * 9;
    }

    /** CITY-24: the main street to the square at sx, sz along ax, az and straight through it; null when the way is not clear. */
    private CityPlan.Street axisThrough(double ex, double ez, int sx, int sz, int ax, int az, int r) {
        int run = ETOILE_R + AXIS_RUN, px = sx - ax * run, pz = sz - az * run;
        for (int k = 0; k <= run + r + 12; k += 3) if (!inside(px + ax * k, pz + az * k) || !clear(px + ax * k, pz + az * k)) return null;
        List<double[]> in = growEntry(ex, ez, Math.atan2(az, ax), px, pz);
        if (in.isEmpty() || Math.hypot(in.get(in.size() - 1)[0] - px, in.get(in.size() - 1)[1] - pz) > 0.5) return null;
        for (double[] pt : in) if (Math.hypot(pt[0] - sx, pt[1] - sz) < r + 12) return null;   // the way to it crosses the square's ground
        List<double[]> pts = new ArrayList<>(in);
        for (int k = 3; k <= run + 2 * p.radius; k += 3) {             // on to the far edge (or the first water)
            double x = px + ax * k, z = pz + az * k;
            if (!inside(x, z) || !clear(x, z)) break;
            pts.add(new double[]{x, z});
        }
        CityPlan.Street st = street(0, pts, hasRoad ? roadY : Double.NaN);
        if (st == null) return null;
        int c = nearest(st, sx, sz);
        if (Math.hypot(st.x[c] - sx, st.z[c] - sz) > 1 || c + r + 12 >= st.n()) return null;   // cut short before the square's far side
        return st;
    }

    /**
     * CITY-24: the square on the main street as grown through its place ({@link #axisStreet}): its middle the street's sample there
     * (straight on the compass), its radius the largest from the place's down to ETOILE_MIN whose ground is dry and nine tenths within
     * streetCut of the level, its level the median ground under it (else the street's own there); the street flattened over it and
     * held to the grade from there (a cone round the flat stretch), the road's end where it was. The street as it was, and no round
     * square, when none will do.
     */
    private CityPlan.Street squareSite(CityPlan.Street m) {
        if (sqR == 0) return m;
        int c = nearest(m, sqX, sqZ), r0 = sqR;
        sqR = 0;
        int ax = (int) Math.round(m.dx[c]), az = (int) Math.round(m.dz[c]);
        if (Math.hypot(m.x[c] - sqX, m.z[c] - sqZ) > 1 || Math.abs(ax) + Math.abs(az) != 1 || Math.abs(m.dx[c] * ax + m.dz[c] * az) < 0.999) {
            plan.log.add("square: the main street is not straight on the compass at its place");
            return m;
        }
        int x0 = (int) Math.round(m.x[c]), z0 = (int) Math.round(m.z[c]);
        for (int rr = r0; rr >= ETOILE_MIN; rr -= 2) {
            List<Integer> gs = new ArrayList<>();
            boolean dry = true;
            for (int x = x0 - rr; x <= x0 + rr && dry; x++)
                for (int z = z0 - rr; z <= z0 + rr && dry; z++) {
                    if (Math.hypot(x - x0, z - z0) > rr + 0.5) continue;
                    if (!inside(x, z) || wet(x, z)) dry = false;
                    else gs.add(g(x, z));
                }
            if (!dry) continue;
            java.util.Collections.sort(gs);
            for (int lev : new int[]{gs.get(gs.size() / 2), m.level[c]}) {
                int near = 0;
                for (int gv : gs) if (Math.abs(gv - lev) <= p.streetCut) near++;
                if (near * 10 < gs.size() * 9) continue;
                int[] lv = m.level.clone();
                int a0 = c, b0 = c;
                while (a0 > 0 && Math.hypot(m.x[a0 - 1] - x0, m.z[a0 - 1] - z0) <= rr + 1) a0--;
                while (b0 < m.n() - 1 && Math.hypot(m.x[b0 + 1] - x0, m.z[b0 + 1] - z0) <= rr + 1) b0++;
                for (int i = 0; i < m.n(); i++) {
                    int d = i < a0 ? a0 - i : i > b0 ? i - b0 : 0, cone = (int) Math.floor(d * grade);
                    lv[i] = Math.max(lev - cone, Math.min(lev + cone, lv[i]));
                }
                if (hasRoad && lv[0] != m.level[0]) continue;                 // the road's end stays where it is
                sqR = rr; sqX = x0; sqZ = z0; sqLev = lev; sqAx = ax; sqAz = az;
                plan.log.add("square: radius " + rr + ", level " + lev + " (the street's own " + m.level[c] + "), the main street flattened over samples " + a0 + "-" + b0);
                return new CityPlan.Street(m.kind, m.x, m.z, m.dx, m.dz, lv);
            }
        }
        plan.log.add("square: no round square fits on the street as laid (ground wet or too steep): the plain square");
        return m;
    }

    /**
     * CITY-24: the round square: a ring road RING_ROAD wide round an island paved in rings and rays, a kerb between; earth under it
     * faced with masonry at its rim; the main street's cells in it repaved as the square's (the tram ends at its rim); candelabra
     * between the avenues; the landmark in the middle; the ring for the houses round it.
     */
    private void etoileSquare() {
        int island = sqR - RING_ROAD - 1;
        for (int x = sqX - sqR; x <= sqX + sqR; x++)
            for (int z = sqZ - sqR; z <= sqZ + sqR; z++) {
                double d = Math.hypot(x - sqX, z - sqZ);
                if (d > sqR + 0.5) continue;
                long c = CityPlan.cell(x, z);
                int ground = g(x, z);
                for (int y = ground + 1; y < sqLev; y++) plan.set(x, y, z, d > sqR - 0.5 ? "minecraft:stone_bricks" : "minecraft:dirt");
                plan.set(x, sqLev, z, etoilePaving(x, z, d, island));
                for (int y = sqLev + 1; y <= Math.max(ground, sqLev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
                putStreet(c, sqLev);
                plan.kinds.putValue(c, 2);                                // the main street's cells in it too (the tram ends at its rim)
                h.put(c, sqLev);
                fixed.put(c, sqLev);
                taken.add(c);
            }
        // the landmark: the town's (by its seed); the gate wants the larger island
        if (!p.mut(CityParams.MUT_NO_IDENTITY)) {
            int design = (int) Math.floorMod(seed * 0x2545F4914F6CDD1DL >>> 17, 2L);
            if (CityMonuments.reach(design) > island) design = CityMonuments.ARC;
            if (CityMonuments.reach(design) <= island) {
                Set<Long> stands = CityMonuments.build(design, plan, sqX, sqZ, sqLev, sqAx, sqAz, quartzTown);
                for (long c : stands) standAside(c);
                monument = design;
                plan.landmark = CityMonuments.NAMES[design];
                plan.monument.addAll(stands);
            }
        }
        // candelabra on the island's edge, between the avenues
        for (int k = 0; k < 8; k++) {
            double a = (k + 0.5) * Math.PI / 4;
            int x = (int) Math.round(sqX + Math.cos(a) * (island - 2)), z = (int) Math.round(sqZ + Math.sin(a) * (island - 2));
            long c = CityPlan.cell(x, z);
            if (!plan.street.containsKey(c) || plan.kinds.value(c) == 0) continue;
            for (int y = 1; y <= 4; y++) plan.set(x, sqLev + y, z, "minecraft:polished_blackstone_wall");
            plan.set(x, sqLev + 5, z, "minecraft:lantern[hanging=false]");
            standAside(c);
        }
        plan.squareRadius = sqR;
        plan.squareLevel = sqLev;
        plan.squareX = sqX;
        plan.squareZ = sqZ;
        // the ring along the rim (its pavement's outer edge on the square's): the houses round the square front it
        // CITY-46 (v51): its middle as far in as the streets are wider (the houses' fronts on the square's rim, as they were)
        double rc = p.version >= 51 ? sqR - (p.streetHalf + p.pavement) : sqR - 5;
        int n = (int) Math.round(2 * Math.PI * rc);
        double[] rx = new double[n], rz = new double[n], rdx = new double[n], rdz = new double[n];
        int[] rl = new int[n];
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            rx[i] = sqX + Math.cos(a) * rc; rz[i] = sqZ + Math.sin(a) * rc; rdx[i] = -Math.sin(a); rdz[i] = Math.cos(a); rl[i] = sqLev;
        }
        ring = new CityPlan.Street(1, rx, rz, rdx, rdz, rl);
        turned.add(ring);
        plan.log.add("square: landmark " + (monument < 0 ? "none" : CityMonuments.NAMES[monument]) + ", island " + island);
    }

    /** CITY-24: a cell of the square something stands on (the landmark, a candelabrum): no longer the square's, set aside. */
    private void standAside(long c) {
        removeStreet(c);
        plan.streetKind.remove(c);
        monumentZone.add(c);
        taken.add(c);
        fixed.put(c, sqLev);
        h.put(c, sqLev);
    }

    /** CITY-24: the round square's paving: the ring road in the town's setts, a kerb, the island in rings and eight rays. */
    private String etoilePaving(int x, int z, double d, int island) {
        if (d > island + 0.5) return roadBlock(x, z);
        if (d > island - 0.5) return "minecraft:smooth_stone";
        double ray = Double.MAX_VALUE;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4, along = (x - sqX) * Math.cos(a) + (z - sqZ) * Math.sin(a);
            if (along > 0) ray = Math.min(ray, Math.abs((z - sqZ) * Math.cos(a) - (x - sqX) * Math.sin(a)));
        }
        if (ray < 0.75) return "minecraft:polished_andesite";
        int r = (int) Math.floor(d);
        if (r % 6 == 0) return "minecraft:stone_bricks";
        return squareStyle == 1 && r % 6 == 3 ? "minecraft:bricks" : pick(x, z, "minecraft:andesite", "minecraft:andesite", "minecraft:polished_andesite");
    }

    /**
     * CITY-24: streets out of the square: {@code cross} - the avenue square to the main axis, both ways, straight out to the town's
     * edge, the first water, the airport's ground or a street it meets (it is the middle one of the side streets, laid before them);
     * else the four diagonals (laid once the side streets stand), each from the square to the first street it meets - the star of
     * the Etoile round the square, the grid beyond it whole - lined with turned houses.
     */
    private void avenues(int hw, boolean cross) {
        double start = sqR - 4;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4, ux = Math.cos(a), uz = Math.sin(a), along = Math.abs(ux * sqAx + uz * sqAz);
            if (cross ? along > 0.1 : k % 2 == 0) continue;               // the cross avenue now, or the diagonals
            List<double[]> raw = new ArrayList<>();
            raw.add(new double[]{sqX + ux * start, sqZ + uz * start});
            String end = "the edge";
            for (double d = start + 3; d <= 2 * p.radius; d += 3) {
                double x = sqX + ux * d, z = sqZ + uz * d;
                if (!inside(x, z) || !clear(x, z)) { end = !inside(x, z) ? "the edge" : "water or set-aside ground at " + (int) d; break; }
                raw.add(new double[]{x, z});
                if (d > sqR + 3 && plan.street.containsKey(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) { end = "a street at " + (int) d; break; }   // met a street: joined
            }
            if (raw.size() < 6) { plan.log.add("avenue " + k + ": no room (" + end + ")"); continue; }
            CityPlan.Street st = street(1, raw, sqLev), cl = st == null ? null : clip(st, hw);
            if (cl == null || !lay(cl, hw)) { plan.log.add("avenue " + k + ": not laid (" + (st == null ? "too steep by the square" : cl == null ? "meets a street off its level" : "joins nothing") + ", ends at " + end + ")"); continue; }
            CityPlan.Street laid = plan.streets.get(plan.streets.size() - 1);
            avenues.add(laid);
            if (k % 2 == 1) turned.add(laid);
        }
        plan.avenues = avenues.size();
        if (!cross) plan.log.add("avenues " + avenues.size());
    }

    /**
     * CITY-24b (user 11-05 "首都街道不用非得是直线交叉 你可以用斜线或者曲线去盖 只不过有些房子也是斜的盖"): the capital's streets as
     * Paris and Karlsruhe have them, radiating from the square and ringing it instead of a grid: avenues every 45 degrees (the main
     * axis two of them) from the square out to the edge, the first water, the airport's ground or a street; rings every RING_GAP
     * from the square (arcs from avenue to avenue, broken where the ground is wet or set aside); from the second ring out, where the
     * sectors widen, a street midway between two avenues. Every street off the compass takes turned houses.
     */
    static final int RING_GAP = 40, RING_FIRST = 36;
    /** CITY-24b: the ring whose arcs the streets midway between avenues start from is MID_FROM - 1. */
    static final int MID_FROM = 3;

    private double radiant(CityPlan.Street main, int hw, List<CityPlan.Street> sides) {
        double a0 = Math.atan2(sqAz, sqAx);
        double[] reach = new double[16];                         // how far each of 16 directions' street goes from the square's middle
        for (int i = 0; i < main.n(); i++) {                     // the main axis: directions 0 and 8
            double d = Math.hypot(main.x[i] - sqX, main.z[i] - sqZ), along = (main.x[i] - sqX) * sqAx + (main.z[i] - sqZ) * sqAz;
            if (Math.abs((main.z[i] - sqZ) * sqAx - (main.x[i] - sqX) * sqAz) > 2) continue;   // off the axis (the way in to it)
            int idx = along >= 0 ? 0 : 8;
            reach[idx] = Math.max(reach[idx], d);
        }
        for (int k = 1; k < 8; k++) {
            if (k == 4) continue;
            CityPlan.Street st = ray(a0 + k * Math.PI / 4, sqR - 4, hw);
            if (st == null) continue;
            avenues.add(st);
            if (k % 2 == 1) turned.add(st);
            reach[2 * k] = far(st);
        }
        plan.avenues = avenues.size();
        int rings = 0, arcs = 0, mids = 0;
        double outer = sqR;
        for (int ring = 1; ; ring++) {
            double r = sqR + RING_FIRST + RING_GAP * (ring - 1);
            if (r > p.radius - 16 || r > innerRings()) break;    // CITY-34: the rings round the old town only; a grid beyond
            if (ring >= MID_FROM)                                // the sectors widen: a street midway between two avenues, from the ring before out
                for (int idx = 1; idx < 16; idx += 2) {
                    double r0 = r - RING_GAP, a = a0 + idx * Math.PI / 8;
                    if (reach[idx] > 0 || reach[idx - 1] < r0 - 3 || reach[(idx + 1) % 16] < r0 - 3) continue;
                    if (!plan.street.containsKey(CityPlan.cell((int) Math.round(sqX + Math.cos(a) * r0), (int) Math.round(sqZ + Math.sin(a) * r0)))) continue;
                    CityPlan.Street st = ray(a, r0, hw);
                    if (st == null) continue;
                    sides.add(st);
                    turned.add(st);
                    midStreets.add(st);
                    reach[idx] = far(st);
                    mids++;
                }
            List<Integer> at = new ArrayList<>();
            for (int idx = 0; idx < 16; idx++) if (reach[idx] >= r - 3) at.add(idx);
            if (at.isEmpty()) break;
            int laid = 0;
            for (int j = 0; j < at.size(); j++) {
                int from = at.get(j), to = j + 1 < at.size() ? at.get(j + 1) : at.get(0) + 16;
                if (at.size() == 1) to = from + 16;
                for (CityPlan.Street st : arc(r, a0 + from * Math.PI / 8, a0 + to * Math.PI / 8, hw)) { sides.add(st); turned.add(st); laid++; }
            }
            if (laid > 0) { rings++; outer = r; }
            arcs += laid;
        }
        plan.log.add("radiant: avenues " + avenues.size() + ", rings " + rings + " (" + arcs + " arcs, the outermost " + (int) outer + "), streets between avenues " + mids);
        return outer;
    }

    /**
     * CITY-39 (v45; user 11-14 "这个效果不太行" over a map of an island capital in the game: its rings broken by a bay and the ponds
     * left whole sectors without a street, green inside the town; on the checks' bay capital the same west of the square and inside
     * the freight line's loop): once the streets, the port and the station stand (before the freight line and the airport's works),
     * the town's free dry ground - inside its edge
     * by GAP_EDGE (the fringe stays the edge's: CITY-34/35), nobody's, not water - farther than GAP_REACH from every street (a lot's
     * depth and its garden), in patches of GAP_MIN columns and more, gets a street of its own: from one of the nearest street samples
     * straight in through the patch's farthest point (square off that street when the patch lies about across it, along the compass
     * when it is near) and on to the water, the edge or a street it joins - or, where straight in it meets the water, round it over
     * the land ({@link #gapPath}); only a street that gets into the patch over its free ground counts ({@link #gapNear}); largest
     * patch first, until none is left or GAP_STREETS are laid. A patch no street gets into (beyond water, behind a railway or a slope
     * too steep), or the same one again after a street was laid toward it, is left. The lots take the new streets as any side street
     * (turned houses along one off the compass). Draws no random numbers.
     */
    public static final int GAP_REACH = 22, GAP_MIN = 200, GAP_EDGE = 24, GAP_STREETS = 12, GAP_STREETS_CAPITAL = 40, GAP_TRIES = 6;

    private void gapStreets(int hw, List<CityPlan.Street> sides) {
        int span = (int) Math.ceil(p.radius * (1 + Math.max(EDGE_OUT, TOWN_EDGE_OUT))) + 4, size = 2 * span + 1, x0 = cx - span, z0 = cz - span;
        int cap = p.capital ? GAP_STREETS_CAPITAL : GAP_STREETS, laid = 0, left = 0, unreached = 0, lastDk = -1, lastN = -1;
        boolean[] tried = new boolean[size * size], roomy = new boolean[size * size];
        int[] dist = new int[size * size], comp = new int[size * size];
        // Dilate the wet mask once, including the halo inspected by clear().
        int reach = dry();
        java.util.Arrays.fill(roomy, true);
        for (int j = -reach; j < size + reach; j++) for (int i = -reach; i < size + reach; i++) {
            if (!inside(x0+i,z0+j) || !wet(x0+i,z0+j)) continue;
            for (int dz = -reach; dz <= reach; dz++) {
                if (j+dz < 0 || j+dz >= size) continue;
                int width = (int)Math.sqrt(reach*reach-dz*dz);
                int lo = Math.max(0,i-width), hi = Math.min(size,i+width+1);
                if (lo < hi) java.util.Arrays.fill(roomy,(j+dz)*size+lo,(j+dz)*size+hi,false);
            }
        }
        int[] queue = new int[size * size];
        boolean[] openGround = new boolean[p.radius >= CityParams.TOWN_RADIUS ? size * size : 0];
        for (int k=0; k<openGround.length; k++) {
            if ((k & 4095) == 0) CityPlan.checkpoint();
            int x=x0+k%size, z=z0+k/size;
            openGround[k]=gapFree(x,z,CityPlan.cell(x,z));
        }
        boolean[] free = new boolean[dist.length];
        for (int round = 0; laid < cap && round < 3 * cap; round++) {
            CityPlan.checkpoint();
            // how far each free cell is from a street (8 ways round, through free ground and streets only)
            java.util.Arrays.fill(dist, Integer.MAX_VALUE);
            int head = 0, tail = 0;
            for (long c : plan.street.keySet()) {
                int i = CityPlan.cellX(c)-x0, j = CityPlan.cellZ(c)-z0;
                if (i>=0 && j>=0 && i<size && j<size) { dist[j*size+i]=0; free[j*size+i]=false; }
            }
            for (int k=0; k<dist.length; k++) {
                if (dist[k]==0) queue[tail++]=k;
                else if (openGround.length==0) {
                    int x=x0+k%size, z=z0+k/size;
                    free[k]=gapFree(x,z,CityPlan.cell(x,z));
                } else free[k] = openGround[k];
            }
            while (head < tail) {
                int k = queue[head++], kx = k % size, kz = k / size;
                for (int dz = -1; dz <= 1; dz++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = kx + dx, nz = kz + dz;
                        if ((dx | dz) == 0 || nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                        int m = nz * size + nx;
                        if (!free[m] || dist[m] != Integer.MAX_VALUE) continue;
                        dist[m] = dist[k] + 1;
                        queue[tail++] = m;
                    }
            }
            // the patches of ground far from every street, inside the edge by GAP_EDGE
            java.util.Arrays.fill(comp, -1);
            int best = -1, bestN = 0;
            List<int[]> patches = new ArrayList<>();             // {first cell, columns}
            for (int k = 0; k < size * size; k++) {
                if (comp[k] != -1 || !deep(k, size, x0, z0, free, dist, tried)) continue;
                int id = patches.size(), n = 0;
                head = 0; tail = 0; queue[tail++] = k; comp[k] = id;
                while (head < tail) {
                    int q = queue[head++], qx = q % size, qz = q / size;
                    n++;
                    for (int dz = -1; dz <= 1; dz++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = qx + dx, nz = qz + dz;
                            if ((dx | dz) == 0 || nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                            int m = nz * size + nx;
                            if (comp[m] != -1 || !deep(m, size, x0, z0, free, dist, tried)) continue;
                            comp[m] = id;
                            queue[tail++] = m;
                        }
                }
                patches.add(new int[]{k, n});
                if (n >= GAP_MIN && n > bestN) { bestN = n; best = id; }
            }
            if (best < 0) break;
            // its farthest point from the streets (no street reaches it at all: its point nearest the town's middle)
            int dk = -1;
            for (int k = 0; k < size * size; k++) {
                if (comp[k] != best) continue;
                if (dk < 0) { dk = k; continue; }
                boolean fin = dist[k] != Integer.MAX_VALUE, dfin = dist[dk] != Integer.MAX_VALUE;
                if (fin && (!dfin || dist[k] > dist[dk])) dk = k;
                else if (!fin && !dfin && Math.hypot(k % size + x0 - cx, k / size + z0 - cz) < Math.hypot(dk % size + x0 - cx, dk / size + z0 - cz)) dk = k;
            }
            double tx = dk % size + x0, tz = dk / size + z0;
            if (dk == lastDk && bestN == lastN) {               // a street laid toward it served none of it: given up
                for (int k = 0; k < size * size; k++) if (comp[k] == best) tried[k] = true;
                left++;
                continue;
            }
            lastDk = dk; lastN = bestN;
            CityPlan.Street got = gapStreet(tx, tz, hw);
            if (got == null) got = gapPath(dk, size, x0, z0, free, roomy, tx, tz, hw);   // straight in it meets the water: round it
            if (got == null) {
                for (int k = 0; k < size * size; k++) if (comp[k] == best) tried[k] = true;
                if (dist[dk] == Integer.MAX_VALUE) unreached++; else left++;
                continue;
            }
            sides.add(got);
            if (Math.min(Math.abs(got.dx[got.n() / 2]), Math.abs(got.dz[got.n() / 2])) > 0.17) turned.add(got);
            laid++;
        }
        plan.gapStreets = laid;
        plan.log.add("gap streets " + laid + " (patches left: " + left + " no street gets into, " + unreached + " no street reaches)");
    }

    /** CITY-39: how far round over the land a gap street goes to a patch the straight ones cannot get into (steps). */
    static final int GAP_PATH = 160;
    /** CITY-46: how far out of a narrow tip a gap street's way may go before it needs room for the street's width (steps). */
    static final int GAP_TIP = 12;

    /**
     * CITY-39: a street to the patch's farthest point (cell dk) over the land - round a bay or a pond between it and the streets -
     * from the nearest street the free ground with room for a street (no water within its half width and pavement) leads to, within
     * GAP_PATH steps; laid, or null.
     */
    private CityPlan.Street gapPath(int dk, int size, int x0, int z0, boolean[] free, boolean[] roomy, double tx, double tz, int hw) {
        int[] from = new int[size * size], depth = new int[size * size], queue = new int[size * size];
        java.util.Arrays.fill(from, -1);
        int head = 0, tail = 0, hit = -1;
        queue[tail++] = dk; from[dk] = dk;
        while (head < tail && hit < 0) {
            int k = queue[head++], kx = k % size, kz = k / size;
            if (depth[k] >= GAP_PATH) continue;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                int nx = kx + d[0], nz = kz + d[1];
                if (nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                int m = nz * size + nx;
                if (from[m] != -1) continue;
                if (streetLevels.containsKey(CityPlan.cell(x0 + nx, z0 + nz))) { from[m] = k; hit = m; break; }
                // CITY-46 (v51): the patch's farthest point may be a narrow tip (no room for a street's width there): the first
                // GAP_TIP steps out of it over any free ground (the bay capital's peninsula, its tip between two waters: every round
                // stopped at its first cell; the street's end over the tip is clipped as any gap street's)
                if (!free[m] || (!roomy[m] && !(p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) && depth[k] < GAP_TIP))) continue;
                from[m] = k; depth[m] = depth[k] + 1;
                queue[tail++] = m;
            }
        }
        if (hit < 0) return null;
        List<int[]> cells = new ArrayList<>();                  // from the street to the patch
        for (int k = hit; ; k = from[k]) { cells.add(new int[]{x0 + k % size, z0 + k / size}); if (k == dk) break; }
        if (cells.size() < 12) return null;
        List<double[]> raw = new ArrayList<>();
        for (int i = 0; i < cells.size(); i += 4) raw.add(new double[]{cells.get(i)[0], cells.get(i)[1]});
        int[] last = cells.get(cells.size() - 1);
        if (raw.get(raw.size() - 1)[0] != last[0] || raw.get(raw.size() - 1)[1] != last[1]) raw.add(new double[]{last[0], last[1]});
        Integer pin = plan.street.get(CityPlan.cell(cells.get(0)[0], cells.get(0)[1]));
        CityPlan.Street cand = street(1, raw, pin != null ? pin : Double.NaN);
        if (cand != null) cand = clip(cand, hw, true);
        if (cand == null) return null;
        if (!touches(cand, gapNear(tx, tz)) || onRail(cand, hw)) return null;
        if (!lay(cand, hw)) return null;
        return plan.streets.get(plan.streets.size() - 1);
    }

    /** CITY-39: a column a gap street may cross or lots may take: inside the edge, dry, no one's ground. */
    private boolean gapFree(int x, int z, long c) {
        if (!inside(x, z) || wet(x, z) || water(x, z)) return false;
        return !taken.contains(c) && !lots.contains(c) && !plan.rail.contains(c) && !plan.railWorks.contains(c) && !plan.quayCells.contains(c)
                && !plan.harbour.contains(c) && !plan.haven.contains(c) && !plan.portQuay.contains(c) && !plan.runway.contains(c);
    }

    /** CITY-39: a cell of a patch: free, farther than GAP_REACH from every street, GAP_EDGE inside the edge, not given up on. */
    private boolean deep(int k, int size, int x0, int z0, boolean[] free, int[] dist, boolean[] tried) {
        if (!free[k] || tried[k] || dist[k] <= GAP_REACH) return false;
        double x = k % size + x0, z = k / size + z0;
        return Math.hypot(x - cx, z - cz) <= edge(x, z) - GAP_EDGE;
    }

    /**
     * CITY-39: a street toward (tx, tz) from one of the GAP_TRIES nearest street samples (10 apart), laid, or null: straight out
     * (square off the street it leaves when that is within 35 degrees, along the compass when within 12) to the water, the edge or a
     * street it joins; only one whose middle line comes within GAP_REACH of the point over the free ground ({@link #gapNear}).
     */
    /**
     * CITY-39: the columns within GAP_REACH steps (8 ways round) of (tx, tz) over free ground: a gap street gets into its patch when
     * its middle line runs through one (a street stopped short of the patch by a railway or a works' ground came as near as the crow
     * flies and served none of it: the checks' bay town laid the same one twelve times).
     */
    private CityGapReach gapNear(double tx, double tz) {
        if (reach == null) reach = new CityGapReach(GAP_REACH);
        return reach.search((int) Math.round(tx), (int) Math.round(tz), freeGround);
    }

    // gapStreet and its fallback gapPath consume the result before the next query.
    private CityGapReach reach;
    private final CityGapReach.Ground freeGround = (x, z) -> gapFree(x, z, CityPlan.cell(x, z));

    /** CITY-46: water on the straight line from (x0, z0) to (x1, z1). */
    private boolean wetBetween(double x0, double z0, double x1, double z1) {
        double l = Math.hypot(x1 - x0, z1 - z0);
        for (double d = 0; d <= l; d += 1) if (wet((int) Math.round(x0 + (x1 - x0) * d / l), (int) Math.round(z0 + (z1 - z0) * d / l))) return true;
        return false;
    }

    private static boolean touches(CityPlan.Street st, CityGapReach near) {
        for (int k = 0; k < st.n(); k++) if (near.contains((int) Math.round(st.x[k]), (int) Math.round(st.z[k]))) return true;
        return false;
    }

    /**
     * CITY-39: a gap street's paving would reach a railway's track or its works (laid after the freight line, it ran over the track
     * where no level crossing was made: the checks' bay town, 28 track blocks off any street's paving).
     */
    private boolean onRail(CityPlan.Street st, int hw) {
        if (plan.rail.isEmpty() && plan.railWorks.isEmpty()) return false;
        int w = half(st, hw) + p.pavement + 1;
        for (int k = 0; k < st.n(); k++)
            for (int l = -w; l <= w; l++) {
                long c = CityPlan.cell((int) Math.round(st.x[k] - st.dz[k] * l), (int) Math.round(st.z[k] + st.dx[k] * l));
                if (plan.rail.contains(c) || plan.railWorks.contains(c)) return true;
            }
        return false;
    }

    private CityPlan.Street gapStreet(double tx, double tz, int hw) {
        CityGapReach into = gapNear(tx, tz);
        List<double[]> near = new ArrayList<>();                 // {distance, street index, sample}
        for (int si = 0; si < plan.streets.size(); si++) {
            CityPlan.Street st = plan.streets.get(si);
            for (int i = 3; i < st.n() - 3; i++) {
                long c = CityPlan.cell((int) Math.round(st.x[i]), (int) Math.round(st.z[i]));
                if (!streetLevels.containsKey(c) || plan.bridge.contains(c)) continue;
                near.add(new double[]{Math.hypot(st.x[i] - tx, st.z[i] - tz), si, i});
            }
        }
        near.sort(java.util.Comparator.comparingDouble((double[] o) -> o[0]).thenComparingDouble(o -> o[1]).thenComparingDouble(o -> o[2]));
        List<double[]> from = new ArrayList<>(), across = new ArrayList<>();
        // CITY-46 (v51): first from the streets with dry ground straight to the patch, then those across water (the streets 4 wider,
        // mc-river-hills' east bank was left between the river and its outer street: every nearest start was a quay across the river)
        boolean dryFirst = p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS);
        for (double[] o : near) {
            if (from.size() >= GAP_TRIES) break;
            CityPlan.Street st = plan.streets.get((int) o[1]);
            int i = (int) o[2];
            boolean spaced = true;
            for (List<double[]> l : List.of(from, across))
                for (double[] f : l) {
                    CityPlan.Street fs = plan.streets.get((int) f[1]);
                    if (Math.hypot(fs.x[(int) f[2]] - st.x[i], fs.z[(int) f[2]] - st.z[i]) < 10) { spaced = false; break; }
                }
            if (!spaced) continue;
            if (dryFirst && wetBetween(st.x[i], st.z[i], tx, tz)) { across.add(o); continue; }
            from.add(o);
        }
        for (double[] o : across) { if (from.size() >= GAP_TRIES) break; from.add(o); }
        for (double[] f : from) {
            CityPlan.Street st = plan.streets.get((int) f[1]);
            int i = (int) f[2];
            double sx = st.x[i], sz = st.z[i], ux = tx - sx, uz = tz - sz, l = Math.hypot(ux, uz);
            if (l < 1) continue;
            ux /= l; uz /= l;
            double nx = -st.dz[i], nz = st.dx[i];
            if (nx * ux + nz * uz < 0) { nx = -nx; nz = -nz; }
            if (nx * ux + nz * uz > Math.cos(Math.toRadians(35))) { ux = nx; uz = nz; }   // square off the street it leaves
            double a = Math.atan2(uz, ux), snap = Math.round(a / (Math.PI / 2)) * (Math.PI / 2);
            if (Math.abs(Math.IEEEremainder(a - snap, 2 * Math.PI)) < Math.toRadians(12)) { ux = Math.cos(snap); uz = Math.sin(snap); }
            int w = half(st, hw) + p.pavement;
            List<double[]> raw = new ArrayList<>();
            raw.add(new double[]{sx, sz});
            boolean compass = Math.abs(Math.abs(ux) - 1) < 1e-6 || Math.abs(Math.abs(uz) - 1) < 1e-6;
            int[] bridged = null;
            for (double d = 3; d <= 2 * p.radius; d += 3) {
                double x = sx + ux * d, z = sz + uz * d;
                if (!inside(x, z)) break;
                if (!clear(x, z)) {
                    // a river between: along the compass it is bridged (as a compass avenue: span), once, and the street goes on beyond
                    // (the checks' mc-river-hills: its west bank's slope, every street on the east bank)
                    double[] last = raw.get(raw.size() - 1), land = compass && bridged == null ? span(last[0], last[1], Math.atan2(uz, ux)) : null;
                    if (land == null) break;
                    bridged = spans.get(spans.size() - 1);
                    int hops = (int) Math.ceil(Math.hypot(land[0] - last[0], land[1] - last[1]) / 3.0);
                    for (int s2 = 1; s2 <= hops; s2++) raw.add(new double[]{last[0] + (land[0] - last[0]) * s2 / hops, last[1] + (land[1] - last[1]) * s2 / hops});
                    d = (land[0] - sx) * ux + (land[1] - sz) * uz;
                    continue;
                }
                if (!gapFree((int) Math.round(x), (int) Math.round(z), CityPlan.cell((int) Math.round(x), (int) Math.round(z)))
                        && !plan.street.containsKey(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;
                raw.add(new double[]{x, z});
                if (d > w + 9 && plan.street.containsKey(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;   // met a street: joined
            }
            CityPlan.Street cand = raw.size() < 6 ? null : street(1, raw, st.level[i]);
            if (cand != null) cand = clip(cand, hw, true);
            if (cand == null || !touches(cand, into) || onRail(cand, hw) || !lay(cand, hw)) {
                if (bridged != null) unspan(bridged, "its gap street not laid");
                continue;
            }
            return plan.streets.get(plan.streets.size() - 1);
        }
        return null;
    }

    /**
     * CITY-41 (v47; user 11-16 "可以 那就照你的来" to CITY-40's offer: the blocks deeper now, their back gardens large - "可以在大院子里
     * 放后屋或作坊"): the yards behind the houses built on, as a town block of 1900 had its Hinterhof - the workshop, the row of stables
     * or coach houses, the storehouse with its hoist (CityYards) - in the capital and a town of YARD_TOWN_RADIUS and more, once every
     * lot stands. A yard building stands on free ground YARD_STREET to YARD_DEEP from every street (within a block: ground farther out
     * no street serves is CITY-39's, left to its gap streets), YARD_BACK from every house (a yard
     * strip behind the back walls) and more than YARD_WATER from the water (its shore is walled after), YARD_GAP clear round it; its door faces a cell from which a yard path of YARD_PATH steps at most
     * runs over the free ground (a step of a block at most from one to the next, as it lies) between the houses to a street at its
     * level; the path is paved (a front path's paving), the building's floor a block over the path's end. Nearest the town's middle
     * first, the kind the town has fewest of first (largest size that fits), YARDS_CAPITAL / YARDS_TOWN at most. Draws no random
     * numbers (its choices hashed from the place).
     */
    public static final int YARD_STREET = 4, YARD_BACK = 2, YARD_GAP = 2, YARD_PATH = 48, YARDS_CAPITAL = 60, YARDS_TOWN = 10, YARD_TOWN_RADIUS = 150, YARD_WATER = 5, YARD_DEEP = GAP_REACH + 8;
    private static final int[][] DIR4 = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};   // facing 0 N, 1 E, 2 S, 3 W

    private void yards() {
        int span = (int) Math.ceil(p.radius * (1 + Math.max(EDGE_OUT, TOWN_EDGE_OUT))) + 4, size = 2 * span + 1, x0 = cx - span, z0 = cz - span, n = size * size;
        int cap = p.capital ? YARDS_CAPITAL : YARDS_TOWN, placed = 0, pathCells = 0;
        int[] count = new int[CityYards.KINDS.length];
        java.util.function.UnaryOperator<String> colour = p.mut(CityParams.MUT_PLAIN_GROUNDS) || p.mut(CityParams.MUT_MONOTONE) ? null
                : paletteTransform(wallTown, roofTown, quartzTown);
        int[] par = new int[n], queue = new int[n];
        boolean[] walk = new boolean[n];
        int[] gr = new int[n], dWet = new int[n];
        for (int k = 0; k < n; k++) gr[k] = g(x0 + k % size, z0 + k / size);
        // the water kept YARD_WATER off (its shore is walled and railed after: CityShores; an eave over it wrote in the river)
        {
            int head = 0, tail = 0;
            java.util.Arrays.fill(dWet, Integer.MAX_VALUE);
            for (int k = 0; k < n; k++) { int x = x0 + k % size, z = z0 + k / size; if (wet(x, z) && t.wet(x, z) || water(x, z)) { dWet[k] = 0; queue[tail++] = k; } }
            grid4(dWet, queue, head, tail, size, null, YARD_WATER + 1);
        }
        // the distance to a street over the land (not over the water, not to a yard path: those are paved as this goes on), YARD_DEEP
        // at most for a yard building
        int[] dR = new int[n];
        // All yard passes use the same terrain. Only new foundations, margins and paved
        // paths change occupancy. Keep the original row-major BFS seed and tie order.
        int[] streetY = new int[n];
        java.util.Arrays.fill(streetY, Integer.MIN_VALUE);
        for (var entry : plan.street.entrySet()) {
            int sx = CityPlan.cellX(entry.getKey()) - x0, sz = CityPlan.cellZ(entry.getKey()) - z0;
            if (sx >= 0 && sx < size && sz >= 0 && sz < size) streetY[sz * size + sx] = entry.getValue();
        }
        for (int k = 0; k < n; k++) {
            int x = x0 + k % size, z = z0 + k / size;
            long c = CityPlan.cell(x, z);
            walk[k] = streetY[k] == Integer.MIN_VALUE && gapFree(x, z, c);
        }
        {
            int head = 0, tail = 0;
            boolean[] dry = new boolean[n];
            for (int k = 0; k < n; k++) dry[k] = dWet[k] != 0;
            java.util.Arrays.fill(dR, Integer.MAX_VALUE);
            for (int k = 0; k < n; k++) if (streetY[k] != Integer.MIN_VALUE) { dR[k] = 0; queue[tail++] = k; }
            grid4(dR, queue, head, tail, size, dry, YARD_DEEP + 1);
        }
        // Eligibility can only shrink. Exclude the short Manhattan margins once,
        // then update just the new foundation, its apron and the path being paved.
        boolean[] site = new boolean[n];
        for (int k = 0; k < n; k++) site[k] = walk[k] && dR[k] <= YARD_DEEP && dWet[k] > YARD_WATER;
        for (int k = 0; k < n; k++) {
            if (streetY[k] != Integer.MIN_VALUE) excludeYard(site, size, k, YARD_STREET);
            if (lots.contains(CityPlan.cell(x0 + k % size, z0 + k / size))) excludeYard(site, size, k, YARD_BACK);
        }
        // A door must still face at least one potential front-wall cell. Keep the
        // original hypot and row-major ties; skip cells that cannot ever qualify.
        ArrayList<Integer> order = new ArrayList<>();
        for (int k = 0; k < n; k++) if (walk[k] && yardFront(site, size, k)) order.add(k);
        order.sort(java.util.Comparator.comparingDouble((Integer k) -> Math.hypot(k % size + x0 - cx, k / size + z0 - cz)).thenComparingInt(k -> k));
        java.util.Arrays.fill(dR, -1); // recycle the static distance field for reverse path searches
        int cursor = 0;
        while (placed < cap) {
            int got = -1;
            int[] bestRect = null;
            int bestKind = -1, bestFacing = -1;
            for (; cursor < order.size() && got < 0; cursor++) {
                int o = order.get(cursor);
                if (!walk[o] || !yardFront(site, size, o)) continue;
                boolean routed = false;
                int ox = o % size, oz = o / size;
                long hh = CityYards.mix(seed ^ 0x9A4DL, ox + x0, oz + z0);
                Integer[] kinds = {0, 1, 2};
                final int[] cnt = count;
                java.util.Arrays.sort(kinds, java.util.Comparator.comparingInt((Integer kk) -> cnt[kk]).thenComparingInt(kk -> Math.floorMod(kk + (int) (hh & 3), 3)));
                search:
                for (int fi = 0; fi < 4; fi++) {
                    int f = (int) ((fi + (hh >>> 3)) & 3);
                    int dx = ox - DIR4[f][0], dz = oz - DIR4[f][1];             // the door: the front wall's middle, behind the outside cell
                    int[] a = DIR4[(f + 1) % 4];
                    for (int kind : kinds)
                        for (int[] wd : CityYards.SIZES[kind]) {
                            int w = wd[0], d = wd[1], du = w / 2;
                            int ia = dx + a[0] * (-du) - DIR4[f][0] * 0, ja = dz + a[1] * (-du);
                            int ib = dx + a[0] * (w - 1 - du) - DIR4[f][0] * (d - 1), jb = dz + a[1] * (w - 1 - du) - DIR4[f][1] * (d - 1);
                            int i0 = Math.min(ia, ib), i1 = Math.max(ia, ib), j0 = Math.min(ja, jb), j1 = Math.max(ja, jb);
                            if (i0 < 0 || j0 < 0 || i1 >= size || j1 >= size) continue;
                            if (!yardOpen(site, size, i0, i1, j0, j1)) continue;
                            int[] rect = {i0 + x0, j0 + z0, i1 + x0, j1 + z0};
                            if (!relief(rect, gr[o])) continue;
                            if (!routed) {
                                if (!yardRoute(o, size, x0, z0, walk, gr, streetY, par, dR, queue)) break search;
                                routed = true;
                            }
                            boolean clash = false;                       // the yard path not through the building
                            for (int q = o; q != -1 && !clash; q = par[q]) if (q % size >= i0 && q % size <= i1 && q / size >= j0 && q / size <= j1) clash = true;
                            if (clash) continue;
                            got = o; bestRect = rect; bestKind = kind; bestFacing = f;
                            break search;
                        }
                }
            }
            if (got < 0) break;
            int lev = gr[got], floor = lev + 1;
            foundation(bestRect, floor);
            plan.yards.add(CityYards.build(plan, bestKind, bestRect, floor, bestFacing, CityYards.mix(seed ^ 0x9A4EL, bestRect[0], bestRect[1]), colour));
            for (int x = bestRect[0] - YARD_GAP; x <= bestRect[2] + YARD_GAP; x++)       // clear round it
                for (int z = bestRect[1] - YARD_GAP; z <= bestRect[3] + YARD_GAP; z++) {
                    long c = CityPlan.cell(x, z);
                    if (!lots.contains(c) && !plan.street.containsKey(c)) taken.add(c);
                    int ix = x - x0, iz = z - z0;
                    if (ix >= 0 && ix < size && iz >= 0 && iz < size) {
                        int index = iz * size + ix;
                        if (lots.contains(c)) excludeYard(site, size, index, YARD_BACK);
                        site[index] = walk[index] = false;
                    }
                }
            if (!p.mut(CityParams.MUT_YARD_NO_PATH))
                for (int q = got; q != -1; q = par[q]) {
                    long pc = CityPlan.cell(q % size + x0, q / size + z0);
                    if (!plan.street.containsKey(pc)) plan.yardPaths.add(pc);
                    pave(pc, gr[q]);
                    streetY[q] = gr[q];
                    excludeYard(site, size, q, YARD_STREET);
                    walk[q] = false;
                    pathCells++;
                }
            count[bestKind]++;
            placed++;
            cursor--;                                            // the same door cell again: another facing may fit beside it
        }
        plan.log.add("yards: " + placed + " (" + CityYards.KINDS[0] + " " + count[0] + ", " + CityYards.KINDS[1] + " " + count[1] + ", " + CityYards.KINDS[2] + " " + count[2] + "), paths " + pathCells + " columns");
    }

    private static boolean yardFront(boolean[] site, int size, int k) {
        return k >= size && site[k - size] || k < site.length - size && site[k + size]
                || k % size > 0 && site[k - 1] || k % size < size - 1 && site[k + 1];
    }

    private static boolean yardOpen(boolean[] site, int size, int x0, int x1, int z0, int z1) {
        for (int z = z0; z <= z1; z++)
            for (int x = x0; x <= x1; x++) if (!site[z * size + x]) return false;
        return true;
    }

    private static void excludeYard(boolean[] site, int size, int k, int distance) {
        int x = k % size, z = k / size;
        for (int j = Math.max(0, z - distance + 1); j <= Math.min(size - 1, z + distance - 1); j++) {
            int reach = distance - 1 - Math.abs(j - z);
            for (int i = Math.max(0, x - reach); i <= Math.min(size - 1, x + reach); i++) site[j * size + i] = false;
        }
    }

    /**
     * Walk edges are symmetric. Search backwards only for an otherwise viable yard.
     * The former multi-source BFS enqueued street neighbours in row-major order,
     * then traversed DIR4 in order. Among shortest paths it therefore chose the
     * lowest seed index, then the lexicographically first DIR4 sequence from it.
     * Recover that exact path by walking down the distance field from the seed.
     */
    private boolean yardRoute(int door, int size, int x0, int z0, boolean[] walk, int[] gr, int[] street,
                              int[] par, int[] dist, int[] queue) {
        int head = 0, tail = 0, seed = -1;
        queue[tail++] = door;
        dist[door] = 0;
        while (head < tail) {
            int k = queue[head++], x = k % size, z = k / size;
            if (seed >= 0 && dist[k] > dist[seed]) break;
            for (int[] d : DIR4) {
                int i = x + d[0], j = z + d[1];
                boolean in = i >= 0 && j >= 0 && i < size && j < size;
                int m = j * size + i;
                int y = in ? street[m] : plan.street.getOrDefault(CityPlan.cell(x0 + i, z0 + j), Integer.MIN_VALUE);
                if (y != Integer.MIN_VALUE && Math.abs(y - gr[k]) <= 1) {
                    if (seed < 0 || k < seed) seed = k;
                    break;
                }
                if (seed < 0 && dist[k] < YARD_PATH && in && walk[m] && dist[m] < 0 && Math.abs(gr[m] - gr[k]) <= 1) {
                    dist[m] = dist[k] + 1;
                    queue[tail++] = m;
                }
            }
        }
        if (seed >= 0) {
            par[seed] = -1;
            int k = seed;
            while (k != door) {
                int x = k % size, z = k / size, next = -1;
                for (int[] d : DIR4) {
                    int i = x + d[0], j = z + d[1];
                    if (i < 0 || j < 0 || i >= size || j >= size) continue;
                    int m = j * size + i;
                    if (dist[m] == dist[k] - 1 && Math.abs(gr[m] - gr[k]) <= 1) { next = m; break; }
                }
                if (next < 0) throw new IllegalStateException("Disconnected yard distance field");
                par[next] = k;
                k = next;
            }
        }
        for (int i = 0; i < tail; i++) dist[queue[i]] = -1;
        return seed >= 0;
    }

    /** Static four-way distance from water or the original street network, over dry ground if specified. */
    private static void grid4(int[] dist, int[] queue, int head, int tail, int size, boolean[] walk, int max) {
        while (head < tail) {
            int k = queue[head++], kx = k % size, kz = k / size;
            if (dist[k] >= max) continue;
            for (int[] d : DIR4) {
                int nx = kx + d[0], nz = kz + d[1];
                if (nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                int m = nz * size + nx;
                if (dist[m] != Integer.MAX_VALUE) continue;
                if (walk != null && !walk[m]) continue;
                dist[m] = dist[k] + 1;
                queue[tail++] = m;
            }
        }
    }

    /** CITY-24b: how far a street goes from the square's middle. */
    private double far(CityPlan.Street st) {
        double d = 0;
        for (int i = 0; i < st.n(); i++) d = Math.max(d, Math.hypot(st.x[i] - sqX, st.z[i] - sqZ));
        return d;
    }

    /**
     * CITY-24b: a street from radius {@code from} straight out at angle a to the town's edge, the first water or set-aside ground, or a
     * street it meets; pinned to the level of the street it leaves. The street as laid, or null.
     */
    private CityPlan.Street ray(double a, double from, int hw) {
        double ux = Math.cos(a), uz = Math.sin(a);
        List<double[]> raw = new ArrayList<>();
        raw.add(new double[]{sqX + ux * from, sqZ + uz * from});
        boolean compass = Math.abs(Math.abs(ux) - 1) < 1e-6 || Math.abs(Math.abs(uz) - 1) < 1e-6;
        for (double d = from + 3; d <= 2 * p.radius; d += 3) {
            double x = sqX + ux * d, z = sqZ + uz * d;
            if (!inside(x, z)) break;
            if (!clear(x, z)) {
                // CITY-26 (user 11-05 "有河有水你直接搭桥就是了"): a compass avenue meeting a river crosses it on a bridge, on beyond
                double[] last = raw.get(raw.size() - 1), land = compass ? span(last[0], last[1], a) : null;
                if (land == null) break;
                int hops = (int) Math.ceil(Math.hypot(land[0] - last[0], land[1] - last[1]) / 3.0);
                for (int s2 = 1; s2 <= hops; s2++) raw.add(new double[]{last[0] + (land[0] - last[0]) * s2 / hops, last[1] + (land[1] - last[1]) * s2 / hops});
                d = (land[0] - sqX) * ux + (land[1] - sqZ) * uz;
                continue;
            }
            raw.add(new double[]{x, z});
            if (d > from + 9 && plan.street.containsKey(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;   // met a street: joined
        }
        if (raw.size() < 6) return null;
        Integer pin = plan.street.get(CityPlan.cell((int) Math.round(raw.get(0)[0]), (int) Math.round(raw.get(0)[1])));
        CityPlan.Street st = street(1, raw, pin != null ? pin : sqLev);
        if (st != null) st = clip(st, hw);
        if (st == null || !lay(st, hw)) return null;
        return plan.streets.get(plan.streets.size() - 1);
    }

    /**
     * CITY-24b: the ring of radius r from angle a to b (counter-clockwise), in pieces where it is dry, inside and free; each piece
     * pinned to the street it starts on and laid where it joins one. The pieces laid.
     */
    private List<CityPlan.Street> arc(double r, double a, double b, int hw) {
        List<CityPlan.Street> out = new ArrayList<>();
        List<double[]> piece = new ArrayList<>();
        int n = (int) Math.ceil((b - a) * r / 3);
        for (int i = 0; i <= n + 1; i++) {
            double t = a + (b - a) * Math.min(i, n) / n, x = sqX + Math.cos(t) * r, z = sqZ + Math.sin(t) * r;
            boolean ok = i <= n && inside(x, z) && clear(x, z);
            if (ok) piece.add(new double[]{x, z});
            if ((!ok || i == n) && !piece.isEmpty()) {
                if (piece.size() >= 6) {
                    Integer pin = plan.street.get(CityPlan.cell((int) Math.round(piece.get(0)[0]), (int) Math.round(piece.get(0)[1])));
                    CityPlan.Street st = street(1, piece, pin != null ? pin : Double.NaN);
                    if (st != null) st = clip(st, hw);
                    if (st != null && lay(st, hw)) out.add(plan.streets.get(plan.streets.size() - 1));
                }
                piece = new ArrayList<>();
                if (i == n) break;
            }
        }
        return out;
    }

    /**
     * CITY-25: the anti-aircraft positions: how many of each kind, how far apart at least, how far from the square. PL-016 S4a (user
     * 11-06): the capital 20 guns (6 heavy + 7 light pairs; it had 10 pairs), every other town 8 (2 heavy + 3 light pairs).
     */
    static final int FLAK_HEAVY = 6, FLAK_LIGHT = 7, TOWN_FLAK_HEAVY = 2, TOWN_FLAK_LIGHT = 3, FLAK_APART_HEAVY = 45, FLAK_APART = 28, FLAK_SQUARE = 25;
    /** PL-016 S4a: the guns a town and the capital have (a light position is a pair). */
    public static final int TOWN_GUNS = TOWN_FLAK_HEAVY + 2 * TOWN_FLAK_LIGHT, CAPITAL_GUNS = FLAK_HEAVY + 2 * FLAK_LIGHT;
    /** CITY-25: the ground kept clear round a position (a street tree's crown spreads 2-3 over its trunk). */
    static final double FLAK_APRON = 4.5;

    /**
     * CITY-25 (user 11-05 "城内街道还需要一部分的防空建筑 比如说防空炮阵地 使用cbc的大炮装饰 还要加上沙袋掩体之类的"): anti-aircraft
     * positions (CityFlak) beside the capital's streets, once every street is laid and before the lots take the frontage: a round pit
     * just beyond a pavement, its opening toward it, on the street's level (earth cut or filled up to three under it), its ground
     * free; spread over the town - each kind picked farthest from those already placed - FLAK_HEAVY heavy guns FLAK_APART_HEAVY
     * apart, then FLAK_LIGHT light ones FLAK_APART from any; none within FLAK_SQUARE of the square. PL-016 S4a (user 11-06 "城镇防空圈"):
     * every town has them (TOWN_FLAK_HEAVY, TOWN_FLAK_LIGHT), their muzzles in {@link CityPlan#guns}; where the town is too tight
     * for them so far apart, they come closer (half, then any distance) rather than go missing.
     */
    private void flak(int hw) {
        if (p.mut(CityParams.MUT_NO_FLAK) || !p.capital && p.mut(CityParams.MUT_FLAK_CAPITAL_ONLY)) return;
        int placed = 0;
        for (int kind = CityFlak.HEAVY; kind <= CityFlak.LIGHT; kind++) {
            double r = CityFlak.RADIUS[kind];
            List<double[]> cand = new ArrayList<>();                 // {x, z, level, toward x, toward z}
            Set<Long> seen = new HashSet<>();
            for (CityPlan.Street st : plan.streets)
                for (int i = 6; i < st.n() - 6; i += 3)
                    for (int sd = -1; sd <= 1; sd += 2) {
                        int ws = half(st, hw) + p.pavement;            // CITY-32: beyond the main street's wider pavement
                        double nx = -st.dz[i] * sd, nz = st.dx[i] * sd, off = ws + 0.5 + r;
                        int x0 = (int) Math.round(st.x[i] + nx * off), z0 = (int) Math.round(st.z[i] + nz * off);
                        if (!seen.add(CityPlan.cell(x0, z0))) continue;
                        Integer lev = plan.street.get(CityPlan.cell((int) Math.round(st.x[i] + nx * ws), (int) Math.round(st.z[i] + nz * ws)));
                        if (lev == null) continue;
                        if (sqR > 0 && Math.hypot(x0 - sqX, z0 - sqZ) < sqR + FLAK_SQUARE) continue;
                        if (flakGround(x0, z0, r, lev)) cand.add(new double[]{x0, z0, lev, -nx, -nz});
                    }
            int want = kind == CityFlak.HEAVY ? (p.capital ? FLAK_HEAVY : TOWN_FLAK_HEAVY) : (p.capital ? FLAK_LIGHT : TOWN_FLAK_LIGHT);
            int spread = kind == CityFlak.HEAVY ? FLAK_APART_HEAVY : FLAK_APART;
            for (int k = 0; k < want; k++) {
                double[] best = null;
                double bestD = -1;
                for (int tight = 0; tight < 3 && best == null; tight++) {   // S4a: closer together before one goes missing
                    double apart = tight == 0 ? spread : tight == 1 ? spread / 2.0 : 2 * r + 2;
                    for (double[] c : cand) {
                        double d = Double.MAX_VALUE;
                        for (int[] f : plan.flak) d = Math.min(d, Math.hypot(c[0] - f[1], c[1] - f[2]));
                        if (plan.flak.isEmpty()) d = (p.capital ? -1 : 1) * Math.hypot(c[0] - cx, c[1] - cz);   // the first: the capital's nearest the centre, a town's farthest (its dense middle kept for houses)
                        if (d < apart && !plan.flak.isEmpty() || !flakGround((int) c[0], (int) c[1], r, (int) c[2])) continue;
                        if (best == null || d > bestD) { bestD = d; best = c; }
                    }
                }
                if (best == null) break;
                int x0 = (int) best[0], z0 = (int) best[1], lev = (int) best[2];
                int n = (int) Math.ceil(r);
                for (int x = x0 - n; x <= x0 + n; x++)
                    for (int z = z0 - n; z <= z0 + n; z++) {
                        if (Math.hypot(x - x0, z - z0) > r) continue;
                        long c = CityPlan.cell(x, z);
                        int ground = g(x, z);
                        for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:dirt");
                        for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
                        h.put(c, lev); fixed.put(c, lev); taken.add(c); lots.intern(c);
                    }
                for (int x = x0 - n - 5; x <= x0 + n + 5; x++)                 // an apron kept clear round it (no street trees or furniture, no garden)
                    for (int z = z0 - n - 5; z <= z0 + n + 5; z++) {
                        double d = Math.hypot(x - x0, z - z0);
                        long c = CityPlan.cell(x, z);
                        if (d > r && d <= r + FLAK_APRON && !plan.street.containsKey(c) && !lots.contains(c)) taken.add(c);
                    }
                int[] top = CityFlak.build(kind, plan, x0, z0, lev, best[3], best[4]);
                plan.flak.add(new int[]{kind, x0, z0, lev, top[1]});
                for (int[] m : CityFlak.muzzles(kind, x0, z0, lev, best[3], best[4])) plan.guns.add(new int[]{m[0], m[1] - (p.mut(CityParams.MUT_MUZZLE_ON_BARREL) ? 1 : 0), m[2], kind, plan.flak.size() - 1});
                placed++;
            }
        }
        plan.log.add("flak: " + plan.flak.stream().filter(f -> f[0] == CityFlak.HEAVY).count() + " heavy, " + plan.flak.stream().filter(f -> f[0] == CityFlak.LIGHT).count() + " light, " + plan.guns.size() + " guns");
    }

    /** CITY-25: a pit of radius r at x0, z0 fits on level lev: dry, inside, free of streets, lots and set-aside ground, three of the level. */
    private boolean flakGround(int x0, int z0, double r, int lev) {
        int n = (int) Math.ceil(r) + 1;
        for (int x = x0 - n; x <= x0 + n; x++)
            for (int z = z0 - n; z <= z0 + n; z++) {
                double d = Math.hypot(x - x0, z - z0);
                long c = CityPlan.cell(x, z);
                if (d > r + 1) continue;
                if (d > r) { if (lots.contains(c)) return false; continue; }   // a step clear of any lot
                if (!inside(x, z) || wet(x, z) || taken.contains(c) || lots.contains(c) || streetLevels.containsKey(c) || Math.abs(g(x, z) - lev) > 3) return false;
            }
        return true;
    }

    private void plaza(double px, double pz, int lev0) {
        int x0 = (int) Math.round(px), z0 = (int) Math.round(pz);
        Map<Long, int[]> sq = new HashMap<>();
        for (int x = x0 - p.plaza; x <= x0 + p.plaza; x++)
            for (int z = z0 - p.plaza; z <= z0 + p.plaza; z++) {
                long c = CityPlan.cell(x, z);
                if (!inside(x, z) || wet(x, z) || plan.street.containsKey(c)) continue;
                if (Math.abs(g(x, z) - lev0) > p.streetCut) continue;
                sq.put(c, new int[]{0, lev0});
            }
        // CITY-26 (in the game, user 11-05): the square's edge ramps to the streets through it (a sloping main street left a step
        // of two and more round the flat square)
        if (!p.mut(CityParams.MUT_ROUGH_JOINS)) ramped += rampJoins(sq);
        for (Map.Entry<Long, int[]> e : sq.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = e.getValue()[1];
            int ground = g(x, z);
            for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, (x == x0 - p.plaza || x == x0 + p.plaza || z == z0 - p.plaza || z == z0 + p.plaza) ? "minecraft:stone_bricks" : "minecraft:dirt");
            plan.set(x, lev, z, squarePaving(x - x0, z - z0));
            for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
            putStreet(c, lev);
            plan.kinds.putValue(c, 2);
            h.put(c, lev);
            fixed.put(c, lev);
            taken.add(c);
        }
    }

    // ------------------------------------------------------------------ harbour (CITY-4)

    /** Natural water (not a column the virtual run blocked). */
    /** Water over the column (CITY-8: real shores are dry at y 62, below the sea level of 63: only the water counts). */
    private boolean sea(int x, int z) {
        if (!airportZone.isEmpty() && airportZone.contains(CityPlan.cell(x, z))) return false;   // CITY-21 §11: water the airport filled is its ground
        return t.wet(x, z);
    }

    /**
     * On a coast inside the city: a harbour street from the main street down toward the nearest water, a pier from its end out over
     * the water (5 wide, on posts, railed, lamps at the head, a Create crane), a coastal battery with a CBC cannon beside the pier
     * root, warehouses along the harbour street. Null when the city has no water or the shore stands too high above it.
     */
    /** The sea cell nearest the centre (sampled every two blocks; the sea, not a river), or null. */
    private int[] nearestSea() {
        int wx = 0, wz = 0;
        double bd = Double.MAX_VALUE;
        for (int x = cx - p.radius; x <= cx + p.radius; x += 2)
            for (int z = cz - p.radius; z <= cz + p.radius; z += 2)
                if (inside(x, z) && t.ground(x, z) < sea - 2 && !t.blocked(x, z)) { double d = Math.hypot(x - cx, z - cz); if (d < bd) { bd = d; wx = x; wz = z; } }
        return bd == Double.MAX_VALUE ? null : new int[]{wx, wz};
    }

    private CityPlan.Street harbour(CityPlan.Street main, int hw) {
        int[] ws = nearestSea();
        if (ws == null) return null;
        int wx = ws[0], wz = ws[1];
        int i = nearest(main, wx, wz);
        double hx = wx - main.x[i], hz = wz - main.z[i], hl = Math.hypot(hx, hz);
        if (hl < 1) return null;
        double off = hw + p.pavement;
        List<double[]> raw = new ArrayList<>();
        raw.add(new double[]{main.x[i], main.z[i]});
        LongPredicate avoid = streetLevels::containsKey;
        raw.addAll(grow(main.x[i] + hx / hl * off, main.z[i] + hz / hl * off, Math.atan2(hz, hx), wx, wz, 40, avoid));
        CityPlan.Street st = raw.size() < 6 ? null : street(1, raw, main.level[i]);
        if (st != null) st = clip(st, hw);
        boolean grown = st != null && lay(st, hw);
        if (grown) st = plan.streets.get(plan.streets.size() - 1);
        else {                                     // a street already runs down to the shore (often the main street): the pier starts there
            st = null;
            double near = 16 + off;
            for (CityPlan.Street q : plan.streets) {
                if (q == navalStreet) continue;   // it ends at the naval base's quay, not at the shore
                double d = Math.hypot(q.x[q.n() - 1] - wx, q.z[q.n() - 1] - wz);
                if (d < near) { near = d; st = q; }
            }
            if (st == null) return null;
        }
        int end = st.n() - 1, lev = st.level[end];
        if (lev <= sea || lev - sea > 9) { plan.log.add("harbour street ends " + (lev - sea) + " above the sea: no pier"); return st; }
        int[] root = pier(st.x[end], st.z[end], st.dx[end], st.dz[end], lev);
        if (root != null) battery(root[0], root[1], st.dx[end], st.dz[end], lev);
        plan.log.add(root != null ? "harbour: pier from " + (grown ? "a harbour street" : "the street at the shore") : "harbour: no water ahead of the street end");
        return grown ? st : null;                  // warehouses line a harbour street of its own; an existing street keeps its lots
    }

    /** The pier; returns the cell where it leaves the land {x, z}, or null when it found no water ahead. */
    private int[] pier(double x0, double z0, double dx, double dz, int lev) {
        double nx = -dz, nz = dx;
        // CITY-20 (user 11-04 "希望港口能更大一点"): 9 wide and up to 32 out, a T-head 25 wide at its end (it was 5 wide, 22 out)
        boolean big = !p.mut(CityParams.MUT_SMALL_PORT);
        int half = big ? 8 : 4;
        int over = 0, overMax = big ? 32 : 22, lastK = -1;
        int[] root = null;
        boolean wetSeen = false;
        List<long[]> deck = new ArrayList<>();
        for (int k = 1; k <= 80 && over < overMax; k++) {
            double px = x0 + dx * k, pz = z0 + dz * k;
            int cxk = (int) Math.round(px), czk = (int) Math.round(pz);
            if (!inside(cxk, czk)) break;
            boolean water = sea(cxk, czk);
            if (!water && wetSeen) break;                     // land again beyond the water: a pier ends there
            if (water && !wetSeen) { wetSeen = true; root = new int[]{(int) Math.round(px - dx), (int) Math.round(pz - dz)}; }
            if (water) over++;
            for (int l2 = -half; l2 <= half; l2++) {
                double l = l2 / 2.0;
                int x = (int) Math.round(px + nx * l), z = (int) Math.round(pz + nz * l);
                long c = CityPlan.cell(x, z);
                if (!inside(x, z) || (plan.street.containsKey(c) && plan.kinds.value(c) != 3) || navalSea.contains(c)) continue;
                if (!sea(x, z) && taken.contains(c) && !plan.harbour.contains(c)) continue;
                deck.add(new long[]{c, k, Math.abs(l2) >= half ? 1 : 0, l2});
            }
            lastK = k;
        }
        if (!wetSeen || over < 6) return null;
        boolean tHead = big && over >= 14;
        if (tHead) {
            for (long[] dk : deck) if (dk[1] >= lastK - 4) dk[2] = dk[1] == lastK ? 1 : 0;   // the stem runs on into the head
            for (int k = lastK - 4; k <= lastK; k++)
                for (int l2 = -24; l2 <= 24; l2++) {
                    if (Math.abs(l2) <= half) continue;
                    double l = l2 / 2.0;
                    int x = (int) Math.round(x0 + dx * k + nx * l), z = (int) Math.round(z0 + dz * k + nz * l);
                    long c = CityPlan.cell(x, z);
                    if (!inside(x, z) || !sea(x, z) || navalSea.contains(c) || plan.street.containsKey(c) || taken.contains(c) || plan.harbour.contains(c)) continue;
                    deck.add(new long[]{c, k, Math.abs(l2) >= 23 || k == lastK || k == lastK - 4 ? 1 : 0, l2});
                }
        }
        for (long[] dk : deck) {
            long c = dk[0];
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), k = (int) dk[1];
            boolean edge = dk[2] == 1, water = sea(x, z);
            int ground = t.ground(x, z);
            int l2 = (int) dk[3];
            if (water) {
                plan.set(x, lev, z, "minecraft:spruce_planks");
                boolean post = edge && (k % 4 == 0 || (k == lastK || k == lastK - 4) && Math.floorMod(l2, 8) == 0);
                if (post || (big && !edge && k % 6 == 0 && Math.floorMod(l2, 6) == 0)) for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:spruce_log[axis=y]");
                if (edge) plan.set(x, lev + 1, z, "minecraft:spruce_fence");
                if (edge && k == lastK && Math.floorMod(l2, 8) == 0) plan.set(x, lev + 2, z, "minecraft:lantern[hanging=false]");
                plan.harbour.add(c);
                plan.pier.add(c);
            } else {
                for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                plan.set(x, lev, z, "minecraft:stone_bricks");
                for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
            }
            if (!plan.street.containsKey(c)) { putStreet(c, lev); plan.kinds.putValue(c, 3); }
            h.put(c, lev);
            fixed.put(c, lev);
            taken.add(c);
        }
        // a Create crane near the pier head: a girder mast, an arm out over the water, a rope pulley, rope and magnet (on the stem
        // short of a T-head, its arm reaching past the stem's side)
        int mk = Math.max(1, lastK - (tHead ? 8 : 3));
        int mx = (int) Math.round(x0 + dx * mk + nx), mz = (int) Math.round(z0 + dz * mk + nz);
        for (int y = lev + 1; y <= lev + 8; y++) plan.set(mx, y, mz, CityBlocks.GIRDER);
        int tx = mx, tz = mz;
        for (int a = 1; a <= (big ? 7 : 5); a++) {
            tx = (int) Math.round(mx + nx * a); tz = (int) Math.round(mz + nz * a);
            plan.set(tx, lev + 8, tz, CityBlocks.GIRDER);
            if (sea(tx, tz)) plan.harbour.add(CityPlan.cell(tx, tz));
        }
        plan.set(tx, lev + 7, tz, CityBlocks.PULLEY);
        for (int y = lev + 4; y <= lev + 6; y++) plan.set(tx, y, tz, CityBlocks.ROPE);
        plan.set(tx, lev + 3, tz, CityBlocks.MAGNET);
        return root;
    }

    /** CITY-46 (v51): the coastal battery's platform and the columns its barrel reaches over: a haven's mouth dug later leaves them. */
    private final Set<Long> batteryCells = new HashSet<>();

    /** A coastal battery beside the pier root: a 7 × 7 platform with a CBC big cannon on its mount, aimed out to sea, and ammunition. */
    private void battery(int rx, int rz, double dx, double dz, int lev) {
        double nx = -dz, nz = dx;
        // CITY-7: on the street grid the spot 12 along the shore is often a street; a few more spots along it and back from it
        // CITY-46 (v51): 13 and on (the main street 2 wider each side: its spot 12 along ran onto the pavement), and 11 back too (the
        // strip between the quay street laid later and the water; 16 back it stood on the quay street and narrowed it)
        boolean wide = p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS);
        int[] alongs = wide ? new int[]{13, 14, 18, 22, 26, 30, 34, 38, 42, 11, 9} : new int[]{12, 16, 9, 20, 24, 7, 28, 32, 36, 40};
        int[] backs = wide ? new int[]{4, 10, 11} : new int[]{4, 10};
        for (int tryAt = 0; tryAt < 2 * alongs.length * backs.length; tryAt++) {
            int side = tryAt % 2 == 0 ? 1 : -1, along = alongs[(tryAt / 2) % alongs.length], back = backs[tryAt / (2 * alongs.length)];
            int bx = (int) Math.round(rx + nx * along * side - dx * back), bz = (int) Math.round(rz + nz * along * side - dz * back);
            boolean ok = true;
            for (int x = bx - 3; x <= bx + 3 && ok; x++)
                for (int z = bz - 3; z <= bz + 3 && ok; z++)
                    if (!inside(x, z) || sea(x, z) || t.blocked(x, z) || taken.contains(CityPlan.cell(x, z)) || Math.abs(g(x, z) - lev) > 3) ok = false;
            if (!ok) continue;
            for (int x = bx - 3; x <= bx + 3; x++)
                for (int z = bz - 3; z <= bz + 3; z++) {
                    long c = CityPlan.cell(x, z);
                    int ground = g(x, z);
                    for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                    plan.set(x, lev, z, "minecraft:smooth_stone");
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 3; y++) plan.set(x, y, z, CityPlan.AIR);
                    boolean ring = Math.abs(x - bx) == 3 || Math.abs(z - bz) == 3;
                    if (ring) plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
                    h.put(c, lev); fixed.put(c, lev); taken.add(c); lots.intern(c); plan.lotsCells.add(c);
                    batteryCells.add(c);
                }
            String dir = compass(dx, dz);
            int ux = (int) Math.round(dx), uz = (int) Math.round(dz);
            if (ux != 0 && uz != 0) { if (Math.abs(dx) > Math.abs(dz)) uz = 0; else ux = 0; }
            plan.set(bx, lev + 1, bz, CityBlocks.MOUNT);
            plan.set(bx - ux, lev + 2, bz - uz, CityBlocks.facing(CityBlocks.BREECH, dir));
            for (int k = 0; k < 2; k++) plan.set(bx + ux * k, lev + 2, bz + uz * k, CityBlocks.facing(CityBlocks.CHAMBER, dir));
            for (int k = 2; k < 7; k++) {
                int x = bx + ux * k, z = bz + uz * k;
                batteryCells.add(CityPlan.cell(x, z));
                plan.set(x, lev + 2, z, CityBlocks.facing(CityBlocks.BARREL, dir));
                if (sea(x, z)) plan.harbour.add(CityPlan.cell(x, z));
            }
            // ammunition store: plain barrels (CITY-4 review: real CBC shells and cartridges would be free ammunition for whoever mines them)
            for (int k = -2; k <= 2; k += 2) plan.set(bx - ux * 2 + (uz != 0 ? k : 0), lev + 1, bz - uz * 2 + (ux != 0 ? k : 0), "minecraft:barrel[facing=up]");
            plan.log.add("coastal battery at " + bx + "," + bz);
            return;
        }
    }

    private static String compass(double dx, double dz) {
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? "east" : "west";
        return dz > 0 ? "south" : "north";
    }

    // ------------------------------------------------------------------ the great port (CITY-27)

    /** CITY-27: the harbour water the great port stands on (CityBays), null when the town has none. */
    private CityBays.Harbour port;
    /** Its water with the strip along its shore the basin left out (3 from the land), its middle (a bay's centroid, off an estuary's mouth). */
    private final Set<Long> portAll = new HashSet<>();
    private double portPx, portPz;
    /** The quay's strip (taken before the streets), the port street's way (kept from the streets until it is laid). */
    private final Set<Long> portBand = new HashSet<>(), portWay = new HashSet<>(), portTaken = new HashSet<>(), portKept = new HashSet<>();

    /** Within r (a square) of an estuary's river. */
    private boolean nearChannel(long c, int r) {
        if (port == null || port.channel.isEmpty()) return false;
        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
        for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) if (port.channel.contains(CityPlan.cell(x + i, z + j))) return true;
        return false;
    }
    /** Each run of shore: its points {x, z, -, -, -, arc} in order along it, and its port street's line. */
    private final List<List<double[]>> portRuns = new ArrayList<>();
    private final List<List<double[]>> portLines = new ArrayList<>();
    /** The land's distance (tenths of a block) from the port's water, over the town's dry ground (21 blocks at most). */
    private final Map<Long, Integer> portDist = new HashMap<>();
    /** Piers built: {minX, minZ, maxX, maxZ} of their decks. */
    private final List<int[]> pierBoxes = new ArrayList<>(), craneAt = new ArrayList<>();
    static final int QUAY_DEEP = 75, QUAY_TO = 110, PORT_WAY = 350, PORT_STREET = 155, PIER_EVERY = 44, PIERS = 4, PIER_HALF = 5, PIER_MAX = 48, PIER_MIN = 12, PIER_CLEAR = 20, PIER_GAP = 16, SHIPS = 3, CRANE_GAP = 12;

    /** CITY-27: the harbour water, read once (a river town keeps its river's works). */
    private void findPort() {
        if (p.mut(CityParams.MUT_NO_GREAT_PORT) || riverTown) return;
        CityBays.Harbour h0 = CityBays.find(t, cx, cz, p.radius, p.bridgeSpan / 2 + 1);
        plan.log.add("harbour water: " + h0.why);
        if (h0.kind != CityBays.NONE) port = h0;
    }

    /**
     * CITY-27: the great port's ground, before the side streets take the shore. Its shore: the dry columns beside its water inside
     * the town (not high over the sea, nothing on them yet), walked into runs along it; a run 30 and more along gets the quay (the
     * land within 7.5 of the water: taken) and behind it the port street's way (27 steps in from the quay, never over a street nor
     * within 6 of one: kept from the streets until the port street is laid, 15.5 back from the shore along the land's normal). Along
     * an estuary's river nothing is kept: the town bridges it and builds on its banks first.
     */
    private boolean portSite() {
        if (port == null) return false;
        portAll.addAll(port.water);
        ArrayDeque<long[]> fq = new ArrayDeque<>();
        for (long c : port.water) fq.add(new long[]{c, 0});
        while (!fq.isEmpty()) {                               // the water's strip along the land (the basin keeps 3 off it)
            long[] e = fq.poll();
            if (e[1] >= 4) continue;
            int x = CityPlan.cellX(e[0]), z = CityPlan.cellZ(e[0]);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                if (t.wet(x + d[0], z + d[1]) && portAll.add(m)) fq.add(new long[]{m, e[1] + 1});
            }
        }
        double px = port.mouthX, pz = port.mouthZ;
        if (port.kind == CityBays.ESTUARY)                     // out in the water off the mouth: the coast either side is in sight
            for (int k = 30; k > 0; k -= 2) {
                int x = (int) Math.round(port.mouthX + port.outX * k), z = (int) Math.round(port.mouthZ + port.outZ * k);
                if (port.water.contains(CityPlan.cell(x, z))) { px = x; pz = z; break; }
            }
        if (port.kind == CityBays.BAY) {
            double sx = 0, sz = 0;
            for (long c : port.water) { sx += CityPlan.cellX(c); sz += CityPlan.cellZ(c); }
            px = sx / port.water.size(); pz = sz / port.water.size();
            if (!port.water.contains(CityPlan.cell((int) Math.round(px), (int) Math.round(pz)))) {
                double bd = Double.MAX_VALUE;
                long bc = 0;
                for (long c : port.water) { double d = Math.hypot(CityPlan.cellX(c) - px, CityPlan.cellZ(c) - pz); if (d < bd) { bd = d; bc = c; } }
                px = CityPlan.cellX(bc); pz = CityPlan.cellZ(bc);
            }
        }
        portPx = px; portPz = pz;
        // the shore: the dry columns beside the port's water inside the town (not high over the sea, nothing on them yet),
        // walked into chains along it (each step to a neighbour, 8 ways, a gap of 2 bridged)
        Set<Long> shore = new HashSet<>();
        for (long c : portAll) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int qx = x + d[0], qz = z + d[1];
                long m = CityPlan.cell(qx, qz);
                if (t.wet(qx, qz) || !inside(qx, qz) || shore.contains(m)) continue;
                String why = Math.hypot(qx - cx, qz - cz) > p.radius - 8 ? "beyond the town" : g(qx, qz) > sea + 9 ? "high" : taken.contains(m) || reserved.contains(m) ? "taken" : null;
                if (why == null) shore.add(m); else rayWhy.merge(why, 1, Integer::sum);
            }
        }
        List<Long> left = new ArrayList<>(shore);
        java.util.Collections.sort(left);
        Set<Long> done = new HashSet<>();
        for (long s0 : left) {
            if (done.contains(s0)) continue;
            // from the far end of this piece of shore: walk away from s0 first, then start from where that ended
            long end = walkShore(s0, shore, new HashSet<>(done), null);
            List<double[]> run = new ArrayList<>();
            walkShore(end, shore, done, run);
            portRun(run);
        }
        StringBuilder arcs = new StringBuilder();
        for (List<double[]> r : portRuns) arcs.append(" ").append((int) r.get(r.size() - 1)[5]);
        plan.log.add("great port shore: " + rayWhy + " left out, runs" + arcs);
        if (portRuns.isEmpty()) { plan.log.add("great port: no shore for its quays"); port = null; return false; }
        // the land's distance from the water (Dijkstra, 1 and 1.4 a step) within the town
        java.util.PriorityQueue<long[]> pq = new java.util.PriorityQueue<>((a, b) -> Long.compare(a[1], b[1]));
        for (long c : portAll) pq.add(new long[]{c, 0});
        Map<Long, Integer> best = new HashMap<>();
        while (!pq.isEmpty()) {
            long[] e = pq.poll();
            int x = CityPlan.cellX(e[0]), z = CityPlan.cellZ(e[0]);
            for (int[] d : new int[][]{{1, 0, 10}, {-1, 0, 10}, {0, 1, 10}, {0, -1, 10}, {1, 1, 14}, {1, -1, 14}, {-1, 1, 14}, {-1, -1, 14}}) {
                int qx = x + d[0], qz = z + d[1], nd = (int) e[1] + d[2];
                long m = CityPlan.cell(qx, qz);
                if (nd > PORT_WAY || t.wet(qx, qz) || Math.hypot(qx - cx, qz - cz) > p.radius) continue;
                Integer had = best.get(m);
                if (had != null && had <= nd) continue;
                best.put(m, nd);
                pq.add(new long[]{m, nd});
            }
        }
        portDist.putAll(best);
        for (Map.Entry<Long, Integer> e : best.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (plan.street.containsKey(c) || taken.contains(c) || reserved.contains(c) || t.blocked(x, z)) continue;
            if (e.getValue() <= QUAY_DEEP && Math.hypot(x - cx, z - cz) <= p.radius - 6 && g(x, z) <= sea + 9) portBand.add(c);
        }
        // the way: from the quay's strip inland, never over a street laid nor within 6 of one (the side streets start off them)
        Set<Long> nearStreet = new HashSet<>();
        for (long c : plan.street.keySet()) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int i = -6; i <= 6; i++) for (int j = -6; j <= 6; j++) nearStreet.add(CityPlan.cell(x + i, z + j));
        }
        for (long c : portBand) if (!nearChannel(c, 9)) portTaken.add(c);
        // inland from the strip that is kept (not from an estuary's river banks), (PORT_WAY - QUAY_DEEP) / 10 steps deep
        ArrayDeque<long[]> wq = new ArrayDeque<>();
        for (long c : portTaken) wq.add(new long[]{c, 0});
        Set<Long> wseen = new HashSet<>(portBand);
        while (!wq.isEmpty()) {
            long[] e = wq.poll();
            if (e[1] >= (PORT_WAY - QUAY_DEEP) / 10) continue;
            int x = CityPlan.cellX(e[0]), z = CityPlan.cellZ(e[0]);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                if (!wseen.add(m) || !best.containsKey(m) || plan.street.containsKey(m) || nearStreet.contains(m) || taken.contains(m) || reserved.contains(m) || t.blocked(x + d[0], z + d[1])) continue;
                portWay.add(m);
                wq.add(new long[]{m, e[1] + 1});
            }
        }
        // kept from the streets: not along an estuary's river (the town bridges it and builds on its banks; the quay takes what
        // is left there)
        for (long c : portWay) if (!nearChannel(c, 22)) portKept.add(c);
        reserved.addAll(portTaken); taken.addAll(portTaken); reserved.addAll(portKept);
        // the port street's line along each run: 14.5 back from its shore along the land's normal, smoothed over 7 points
        // CITY-46 (v51): 2 further back (the port street 2 wider each side: the quay in front of it as deep as before; at 15.5 the bay's
        // upper quay was 55 columns, its wall 19)
        double streetBack = (PORT_STREET + (p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) ? 20 : 0)) / 10.0;
        for (List<double[]> r : portRuns) {
            List<double[]> back = new ArrayList<>(), line = new ArrayList<>();
            for (double[] q : r) { double[] sw = seaward((int) q[0], (int) q[1]); back.add(new double[]{q[0] - sw[0] * streetBack, q[1] - sw[1] * streetBack}); }
            for (int i = 0; i < back.size(); i++) {
                double x = 0, z = 0; int c = 0;
                for (int k = Math.max(0, i - 3); k <= Math.min(back.size() - 1, i + 3); k++) { x += back.get(k)[0]; z += back.get(k)[1]; c++; }
                x /= c; z /= c;
                if (Math.hypot(x - cx, z - cz) <= p.radius - 4 && (line.isEmpty() || Math.hypot(x - line.get(line.size() - 1)[0], z - line.get(line.size() - 1)[1]) >= 0.5)) line.add(new double[]{x, z});
            }
            portLines.add(line);
        }
        plan.portKind = CityBays.KINDS[port.kind];
        plan.portWater.addAll(portAll);
        plan.log.add("great port site: " + plan.portKind + ", " + portRuns.size() + " runs of shore, quay " + portBand.size() + " columns, way " + portWay.size());
        return true;
    }

    /**
     * Walks the shore from s0 (to an unvisited neighbour: the 4 ways first, then the diagonals, then within 2), marking what it
     * passes in {@code done}; with {@code run}, adds each point {x, z, 0, 0, 0, arc}. Returns the last cell reached.
     */
    private long walkShore(long s0, Set<Long> shore, Set<Long> done, List<double[]> run) {
        long c = s0;
        done.add(c);
        while (true) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (run != null) run.add(new double[]{x, z, 0, 0, 0, 0});
            long next = Long.MIN_VALUE;
            for (int r = 1; r <= 2 && next == Long.MIN_VALUE; r++)
                for (int pass = 0; pass < 2 && next == Long.MIN_VALUE; pass++)
                    for (int i = -r; i <= r && next == Long.MIN_VALUE; i++)
                        for (int j = -r; j <= r; j++) {
                            if (Math.max(Math.abs(i), Math.abs(j)) != r || (pass == 0 && i != 0 && j != 0)) continue;
                            long m = CityPlan.cell(x + i, z + j);
                            if (shore.contains(m) && !done.contains(m)) { next = m; break; }
                        }
            if (next == Long.MIN_VALUE) return c;
            done.add(next);
            c = next;
        }
    }

    /** A run of shore points kept when it is 30 and more along: its points' arc lengths filled in. */
    private void portRun(List<double[]> run) {
        if (run.size() < 6) return;
        double arc = 0;
        for (int i = 0; i < run.size(); i++) {
            if (i > 0) arc += Math.hypot(run.get(i)[0] - run.get(i - 1)[0], run.get(i)[1] - run.get(i - 1)[1]);
            run.get(i)[5] = arc;
        }
        if (arc >= 30) portRuns.add(run);
    }

    /**
     * CITY-27: the great port, once the town's streets are laid: the port street along each run (where it joins them), the quay
     * from it to the water (sea + 2, ramped to the street; a stone quay wall), the piers out into the water with their containers,
     * the freighters moored along them, the portal cranes, bollards and lamps, and the works at the water's mouth. False when no
     * port street could be laid (the one pier then).
     */
    private boolean greatPort(int hw) {
        if (port == null || portRuns.isEmpty()) return false;
        reserved.removeAll(portKept);
        int w = hw + p.pavement;
        for (List<double[]> line : portLines) {
            // a part of the line with the street's width dry and free all across (not over a creek, the naval base, the quay)
            List<double[]> part = new ArrayList<>();
            // not where a street laid already runs along behind the quay for 36 and more (it is the port's street there); a street
            // that only crosses the line is met
            boolean[] along = new boolean[line.size()];
            for (int i = 0; i < line.size(); i++) along[i] = streetNear(line.get(i)[0], line.get(i)[1], w + 4);
            for (int i = 0; i < line.size(); ) {
                int j = i;
                while (j < line.size() && along[j] == along[i]) j++;
                if (along[i] && j - i < 36) for (int k = i; k < j; k++) along[k] = false;
                i = j;
            }
            for (int i = 0; i <= line.size(); i++) {
                boolean ok = i < line.size() && clear(line.get(i)[0], line.get(i)[1]) && !along[i];
                if (ok) { part.add(line.get(i)); continue; }
                if (part.size() >= 12) {
                    CityPlan.Street st = street(1, part, Double.NaN);
                    boolean laid = st != null && lay(st, hw);
                    // it meets no street of the town: a street to its middle from the nearest street laid, then it again
                    if (!laid && st != null && portLink(part.get(part.size() / 2), hw)) laid = lay(st, hw);
                    if (laid) plan.portStreets.add(plan.streets.get(plan.streets.size() - 1));
                }
                part = new ArrayList<>();
            }
        }
        if (plan.portStreets.isEmpty()) { reserved.removeAll(portTaken); taken.removeAll(portTaken); plan.log.add("great port: no port street joins the town"); port = null; return false; }
        // the quay: the land from the water's edge in to the first street (4 steps through the strip and the way), ramped to the
        // streets it meets; parts that meet none are left to the town
        Map<Long, int[]> quay = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (long c : portBand) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!portTaken.contains(c) && (taken.contains(c) || lots.contains(c) || reserved.contains(c) || plan.street.containsKey(c))) continue;   // the town's since
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (portAll.contains(CityPlan.cell(x + d[0], z + d[1]))) { if (quay.put(c, new int[]{0, sea + 2}) == null) q.add(c); break; }
        }
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                boolean free = portTaken.contains(m) || (!taken.contains(m) && !lots.contains(m) && !reserved.contains(m));
                Integer pd = portDist.get(m);
                if (quay.containsKey(m) || plan.street.containsKey(m) || !free || pd == null || pd > QUAY_TO || !(portBand.contains(m) || portWay.contains(m))) continue;
                if (t.wet(x + d[0], z + d[1]) || g(x + d[0], z + d[1]) > sea + 12) continue;
                quay.put(m, new int[]{0, sea + 2});
                q.add(m);
            }
        }
        // keep the parts that reach a street
        Set<Long> keep = new HashSet<>();
        Set<Long> seen = new HashSet<>();
        for (long c0 : quay.keySet()) {
            if (seen.contains(c0)) continue;
            List<Long> comp = new ArrayList<>();
            boolean meets = false;
            q.add(c0); seen.add(c0);
            while (!q.isEmpty()) {
                long c = q.poll();
                comp.add(c);
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    long m = CityPlan.cell(x + d[0], z + d[1]);
                    if (plan.street.containsKey(m)) meets = true;
                    if (quay.containsKey(m) && seen.add(m)) q.add(m);
                }
            }
            if (meets && comp.size() >= 24) keep.addAll(comp);
        }
        quay.keySet().retainAll(keep);
        reserved.removeAll(portTaken); taken.removeAll(portTaken);   // what is not the quay goes back to the town
        // CITY-29: two levels where the port street stands 3 and more over the water's quay (the upper quay at its level); the rest,
        // and where a street comes down to the water, ramped as before
        Set<Long> upper = p.mut(CityParams.MUT_ONE_LEVEL_QUAY) ? new HashSet<>() : upperQuay(quay);
        Map<Long, int[]> ramps = new HashMap<>(quay);
        ramps.keySet().removeAll(upper);
        if (!p.mut(CityParams.MUT_ROUGH_JOINS)) ramped += rampJoins(ramps);
        for (int pass = 0; pass < 3; pass++) {                     // where the ramp could not meet them all (beside a bridge's ramp): left out
            List<Long> drop = new ArrayList<>();
            for (Map.Entry<Long, int[]> e : quay.entrySet()) {
                int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lv = e.getValue()[1];
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    long m = CityPlan.cell(x + d[0], z + d[1]);
                    Integer ol = plan.street.get(m);
                    int[] qm = quay.get(m);
                    if (qm != null && upper.contains(m) != upper.contains(e.getKey())) continue;   // the wall between the two levels
                    if ((ol != null && Math.abs(ol - lv) >= 2) || (qm != null && Math.abs(qm[1] - lv) >= 2)) { drop.add(e.getKey()); break; }
                }
            }
            if (drop.isEmpty()) break;
            quay.keySet().removeAll(drop);
        }
        upper.retainAll(quay.keySet());
        Set<Long> stairTop = new HashSet<>();
        Map<Long, Integer> stairSide = new HashMap<>();
        if (!upper.isEmpty()) {
            quayStairs(quay, upper, stairTop, stairSide);
            // a part of the lower quay no stair reaches: the wall over it goes, its upper quay ramped down to it as before
            Set<Long> reach = quayReach(quay), demote = new HashSet<>();
            for (long c : quay.keySet()) {
                if (reach.contains(c) || upper.contains(c)) continue;
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) { long m = CityPlan.cell(x + i, z + j); if (upper.contains(m)) demote.add(m); }
            }
            if (!demote.isEmpty()) {
                upper.removeAll(demote);
                stairTop.removeAll(demote);
                for (long c : demote) quay.get(c)[1] = sea + 2;
                Map<Long, int[]> again = new HashMap<>(quay);
                again.keySet().removeAll(upper);
                again.keySet().removeAll(plan.quayStairs);
                if (!p.mut(CityParams.MUT_ROUGH_JOINS)) ramped += rampJoins(again);
                plan.log.add("quay: the wall over " + (quay.size() - reach.size()) + " columns no stair reaches ramped (" + demote.size() + " upper columns)");
            }
        }
        // CITY-46 (v51): a street wider by two each side may come within two of the water, the quay's ramp down from it then ending
        // over the water at sea + 3 or 4 (no quay to moor at): those edge columns left out, the street's own shore there
        if (p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS)) {
            List<Long> high = new ArrayList<>();
            for (Map.Entry<Long, int[]> e : quay.entrySet()) {
                long c = e.getKey();
                if (upper.contains(c) || plan.quayStairs.contains(c) || e.getValue()[1] <= sea + 2) continue;
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                    if (t.wet(x + d[0], z + d[1]) && portAll.contains(CityPlan.cell(x + d[0], z + d[1]))) { high.add(c); break; }
            }
            if (!high.isEmpty()) {
                quay.keySet().removeAll(high);
                plan.log.add("quay: " + high.size() + " edge columns a wide street's ramp held over sea + 2 left to the street's shore");
            }
        }
        List<Long> order = new ArrayList<>(quay.keySet());
        java.util.Collections.sort(order);
        for (long c : order) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = quay.get(c)[1], ground = g(x, z);
            boolean edge = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (t.wet(x + d[0], z + d[1])) edge = true;
            for (int y = Math.min(ground, lev) - (edge ? 3 : 0); y < lev; y++) if (y > ground - (edge ? 4 : 1)) plan.set(x, y, z, edge ? (y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks") : "minecraft:dirt");
            plan.set(x, lev, z, edge ? "minecraft:smooth_stone" : pick(x, z, "minecraft:polished_andesite", "minecraft:stone_bricks", "minecraft:polished_andesite", "minecraft:andesite"));
            for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
            putStreet(c, lev); plan.kinds.putValue(c, 1);
            plan.quayCells.add(c); plan.portQuay.add(c);
            h.put(c, lev); fixed.put(c, lev); taken.add(c); reserved.add(c);
        }
        if (!upper.isEmpty()) quayWall(quay, upper, stairTop, stairSide);
        mouthWorks();                                            // first: the mouth's moles and breakwater before anything takes the water
        // the streets the quay meets along 40 columns and more are the port's streets too (its warehouses' and houses' frontage)
        Map<CityPlan.Street, Integer> meets = new HashMap<>();
        Map<Long, CityPlan.Street> owner = new HashMap<>();
        for (CityPlan.Street st : plan.streets) for (int i = 0; i < st.n(); i++) owner.putIfAbsent(CityPlan.cell((int) Math.round(st.x[i]), (int) Math.round(st.z[i])), st);
        for (long c : plan.portQuay) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            Set<CityPlan.Street> by = new HashSet<>();
            for (int i = -6; i <= 6; i++) for (int j = -6; j <= 6; j++) { CityPlan.Street o = owner.get(CityPlan.cell(x + i, z + j)); if (o != null) by.add(o); }
            for (CityPlan.Street o : by) meets.merge(o, 1, Integer::sum);
        }
        for (CityPlan.Street st : plan.streets) if (meets.getOrDefault(st, 0) >= 40 && !plan.portStreets.contains(st)) plan.portFronts.add(st);
        // the piers, out from the shore every PIER_EVERY along it, then the ships along them, then the cranes, then the edge's furniture
        List<int[]> piers = new ArrayList<>();
        for (List<double[]> run : portRuns) {                  // every 6 along the shore till one stands, then PIER_EVERY on
            double arc = run.get(run.size() - 1)[5];
            for (double at = 12; at < arc - 10 && piers.size() < PIERS; ) {
                int[] pr = pier27(nearestArc(run, at));
                if (pr != null) { piers.add(pr); at += PIER_EVERY; } else at += 6;
            }
        }
        plan.piers = piers.size();
        for (int[] pr : piers) for (int sg = -1; sg <= 1 && plan.ships.size() < SHIPS; sg += 2) shipAlongPier(pr, sg);
        for (List<double[]> run : portRuns) for (double at = 16; at < run.get(run.size() - 1)[5] - 16 && plan.ships.size() < SHIPS; at += 6) shipAlongQuay(nearestArc(run, at));
        for (List<double[]> run : portRuns) for (double at = 8; at < run.get(run.size() - 1)[5] - 6; at += 4) quayCrane(nearestArc(run, at));
        for (int[] pr : piers) pierCranes(pr);
        for (List<double[]> run : portRuns) {
            for (double at = 4; at < run.get(run.size() - 1)[5]; at += 8) {
                double[] pt = nearestArc(run, at);
                int x = (int) pt[0], z = (int) pt[1];
                Integer lev = plan.street.get(CityPlan.cell(x, z));
                if (lev == null || !plan.portQuay.contains(CityPlan.cell(x, z)) || !free27(x, lev + 1, z)) continue;
                boolean lamp = Math.floorMod((int) Math.round(at), 24) == 4;
                plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall");
                if (lamp) { plan.set(x, lev + 2, z, "minecraft:polished_blackstone_wall"); plan.set(x, lev + 3, z, "minecraft:lantern[hanging=false]"); }
            }
        }
        if (!p.mut(CityParams.MUT_NO_MARINA)) marina();          // CITY-29: in the water the port left
        if (!piers.isEmpty()) { int[] pr = piers.get(0); battery(pr[0], pr[1], pr[2], pr[3], pr[7]); }
        plan.log.add("great port: " + plan.portKind + ", port streets " + plan.portStreets.size() + " (and " + plan.portFronts.size() + " of the town's), quay " + plan.portQuay.size() + " columns, piers " + plan.piers + " (" + plan.portPiers.size() + " deck columns), ships " + plan.ships.size() + ", cranes " + plan.cranes + ", harbour lights " + plan.portLights + ", moles " + plan.moleHeads + " (" + plan.moles.size() + " columns); piers missed " + pierWhy + ", ships missed " + shipWhy
                + "; quay: lower " + plan.lowerQuay.size() + ", upper " + plan.upperQuay.size() + " columns, wall " + plan.quayWall.size() + ", stairs " + plan.stairs + " (missed " + stairWhy + "); marina " + (plan.marina.isEmpty() ? "none (" + marinaWhy + ")" : plan.marina.size() + " pontoon columns, " + plan.fingers + " fingers, " + plan.boats.size() + " boats"));
        return true;
    }

    /** CITY-27: a street from the nearest street laid toward (the middle of) a port street's line, as a harbour street grows. */
    private boolean portLink(double[] to, int hw) {
        CityPlan.Street from = null;
        int fi = -1;
        double bd = Double.MAX_VALUE;
        for (CityPlan.Street st : plan.streets)
            for (int i = 0; i < st.n(); i++) { double d = Math.hypot(st.x[i] - to[0], st.z[i] - to[1]); if (d < bd) { bd = d; from = st; fi = i; } }
        if (from == null || bd < 6 || bd > 90) return false;
        double hx = to[0] - from.x[fi], hz = to[1] - from.z[fi], hl = Math.hypot(hx, hz), off = hw + p.pavement;
        List<double[]> raw = new ArrayList<>();
        raw.add(new double[]{from.x[fi], from.z[fi]});
        raw.addAll(grow(from.x[fi] + hx / hl * off, from.z[fi] + hz / hl * off, Math.atan2(hz, hx), to[0], to[1], (int) (hl / 3) + 8, streetLevels::containsKey));
        CityPlan.Street st = raw.size() < 6 ? null : street(1, raw, from.level[fi]);
        if (st != null) st = clip(st, hw);
        boolean ok = st != null && lay(st, hw);
        plan.log.add("port link street " + (ok ? "laid" : "not laid") + " from " + (int) from.x[fi] + "," + (int) from.z[fi] + " (" + (int) bd + " off)");
        return ok;
    }

    /** A street laid within r of (x, z). */
    private boolean streetNear(double x, double z, int r) {
        int ix = (int) Math.round(x), iz = (int) Math.round(z);
        for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) if (i * i + j * j <= r * r && streetLevels.containsKey(CityPlan.cell(ix + i, iz + j))) return true;
        return false;
    }

    /** Nothing planned at (x, y, z) yet (or only air). */
    private boolean free27(int x, int y, int z) {
        String b = plan.get(x, y, z);
        return b == null || b.equals(CityPlan.AIR);
    }

    private static double[] nearestArc(List<double[]> run, double at) {
        double[] best = run.get(0);
        for (double[] q : run) if (Math.abs(q[5] - at) < Math.abs(best[5] - at)) best = q;
        return best;
    }

    /** The way to the port's water from a shore point: the mean offset of its water within 4 (the land's normal). */
    private double[] seaward(int x, int z) {
        double sx = 0, sz = 0;
        for (int i = -4; i <= 4; i++)
            for (int j = -4; j <= 4; j++)
                if (i * i + j * j <= 16 && portAll.contains(CityPlan.cell(x + i, z + j)) && t.wet(x + i, z + j)) { sx += i; sz += j; }
        double l = Math.hypot(sx, sz);
        return l < 1e-9 ? new double[]{1, 0} : new double[]{sx / l, sz / l};
    }

    private final Map<String, Integer> pierWhy = new java.util.TreeMap<>(), shipWhy = new java.util.TreeMap<>(), rayWhy = new java.util.TreeMap<>();

    /** The compass unit nearest (dx, dz). */
    private static int[] axis(double dx, double dz) {
        return Math.abs(dx) >= Math.abs(dz) ? new int[]{dx >= 0 ? 1 : -1, 0} : new int[]{0, dz >= 0 ? 1 : -1};
    }

    /**
     * A pier from the shore point out into the water along the compass unit nearest the water's way: 11 wide, as long as the
     * water ahead less PIER_CLEAR (PIER_MAX at most), clear of the other piers by PIER_GAP, within the town's reach. Returns
     * {rootX, rootZ, ux, uz, first water row, last row, lateral x, level} or null.
     */
    private int[] pier27(double[] pt) {
        int x0 = (int) pt[0], z0 = (int) pt[1];
        double[] sw = seaward(x0, z0);
        int[] u = axis(sw[0], sw[1]);
        int ux = u[0], uz = u[1], lx = -uz, lz = ux;
        int kw = -1, chord = 0;
        for (int k = 1; k <= 200; k++) {
            int x = x0 + ux * k, z = z0 + uz * k;
            boolean w = t.wet(x, z) && portAll.contains(CityPlan.cell(x, z));
            if (kw < 0) { if (w) kw = k; else if (k > 6) { pierWhy.merge("no water ahead", 1, Integer::sum); return null; } continue; }
            if (!w) break;
            chord++;
        }
        if (kw < 0) return null;
        chord++;
        int len = Math.min(PIER_MAX, chord - PIER_CLEAR);
        if (port.kind == CityBays.BAY) len = Math.min(len, chord / 3);    // a third of the bay across at most (its piers point at its middle)
        if (len < PIER_MIN) { pierWhy.merge("short " + chord, 1, Integer::sum); return null; }
        int last = kw + len - 1;
        Integer rootLev = plan.street.get(CityPlan.cell(x0 + ux * (kw - 1), z0 + uz * (kw - 1)));
        if (rootLev == null || !plan.portQuay.contains(CityPlan.cell(x0 + ux * (kw - 1), z0 + uz * (kw - 1)))) { pierWhy.merge("no quay at the root", 1, Integer::sum); return null; }
        int lev = rootLev;
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        List<long[]> deck = new ArrayList<>();
        // row by row out: it ends before the first row it cannot have whole (the town's reach, a work in the water, the land)
        String stop = null;
        for (int k = kw; k <= last && stop == null; k++) {
            List<long[]> row = new ArrayList<>();
            for (int l = -PIER_HALF; l <= PIER_HALF && stop == null; l++) {
                int x = x0 + ux * k + lx * l, z = z0 + uz * k + lz * l;
                long c = CityPlan.cell(x, z);
                if (plan.portQuay.contains(c)) continue;                // a corner of the quay where the shore bends
                if (!t.wet(x, z) || !portAll.contains(c) || !reach(x, z) || taken.contains(c) || plan.street.containsKey(c) || navalSea.contains(c) || t.blocked(x, z) || port.channel.contains(c)) stop = !t.wet(x, z) ? "land" : !portAll.contains(c) ? "not the port's water" : !reach(x, z) ? "reach" : port.channel.contains(c) ? "the river" : "taken";
                else row.add(new long[]{c, k, l});
            }
            if (stop != null) { last = k - 1; break; }
            deck.addAll(row);
        }
        if (last - kw + 1 < PIER_MIN) { pierWhy.merge(stop == null ? "short" : stop, 1, Integer::sum); return null; }
        for (long[] d : deck) {
            int x = CityPlan.cellX(d[0]), z = CityPlan.cellZ(d[0]);
            box[0] = Math.min(box[0], x); box[1] = Math.min(box[1], z); box[2] = Math.max(box[2], x); box[3] = Math.max(box[3], z);
        }
        len = last - kw + 1;
        for (int[] o : pierBoxes) if (box[0] - o[2] < PIER_GAP && o[0] - box[2] < PIER_GAP && box[1] - o[3] < PIER_GAP && o[1] - box[3] < PIER_GAP) { pierWhy.merge("near another", 1, Integer::sum); return null; }
        pierBoxes.add(box);
        for (long[] d : deck) {
            long c = d[0];
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), k = (int) d[1], l = (int) d[2];
            boolean edge = Math.abs(l) == PIER_HALF || k == last;
            for (int y = t.ground(x, z) + 1; y < lev; y++) plan.set(x, y, z, edge ? (y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks") : "minecraft:cobblestone");
            plan.set(x, lev, z, edge ? "minecraft:smooth_stone" : Math.abs(l) <= 1 ? "minecraft:polished_andesite" : "minecraft:smooth_stone");
            putStreet(c, lev); plan.kinds.putValue(c, 3);
            plan.pier.add(c); plan.harbour.add(c); plan.portPiers.add(c);
            h.put(c, lev); fixed.put(c, lev); taken.add(c);
        }
        // its containers: stacks 5 along by 2 across either side of the lane down its middle (l -1..1), 2 or 3 high
        for (int k = kw + 3; k + 5 <= last - 3; k += 7)
            for (int l0 : new int[]{-3, 2}) {
                int x = x0 + ux * k + lx * l0, z = z0 + uz * k + lz * l0;
                CityPortWorks.containers(plan, x, z, ux, uz, lx, lz, lev, 2 + Math.floorMod(k * 7 + l0, 2), seed);
            }
        CityPortWorks.light(plan, x0 + ux * last, z0 + uz * last, lev, pierBoxes.size() % 2 == 1);   // a light at its head
        plan.portLights++;
        plan.log.add("pier at " + x0 + "," + z0 + " out " + len + " along " + ux + "," + uz);
        return new int[]{x0, z0, ux, uz, kw, last, lx, lev, lz};
    }

    /** A freighter moored along a pier's side (sg: which), its stern toward the shore, one block of water between. */
    private void shipAlongPier(int[] pr, int sg) {
        int x0 = pr[0], z0 = pr[1], ux = pr[2], uz = pr[3], kw = pr[4], last = pr[5], lx = pr[6], lz = pr[8];
        int vx = lx * sg, vz = lz * sg, off = PIER_HALF + 2;
        for (int[] sh : CityPortWorks.SHIPS)                     // its bow near the pier's head, else further in along it
            for (int k0 = Math.max(kw + 1, last + 4 - sh[0]); k0 >= kw + 1; k0 -= 2)
                if (moor(x0 + ux * k0 + vx * off, z0 + uz * k0 + vz * off, ux, uz, vx, vz, sh[0], sh[1])) return;
        for (int[] sh : CityPortWorks.SHIPS)
            for (int k0 = Math.max(kw + 1, last + 4 - sh[0]) + 2; k0 <= last; k0 += 2)
                if (moor(x0 + ux * k0 + vx * off, z0 + uz * k0 + vz * off, ux, uz, vx, vz, sh[0], sh[1])) return;
    }

    /** A freighter along the quay at a shore point: its length along the shore, one block off the quay wall. */
    private void shipAlongQuay(double[] pt) {
        int x0 = (int) pt[0], z0 = (int) pt[1];
        double[] sw = seaward(x0, z0);
        int[] v = axis(sw[0], sw[1]);
        int vx = v[0], vz = v[1], ux = -vz, uz = vx;
        int k = 1;
        while (k < 6 && !t.wet(x0 + vx * k, z0 + vz * k)) k++;
        for (int[] sh : CityPortWorks.SHIPS)                     // one block off the wall, else a little further out
            for (int off = k + 1; off <= k + 5; off++) if (moor(x0 + vx * off - ux * (sh[0] / 2), z0 + vz * off - uz * (sh[0] / 2), ux, uz, vx, vz, sh[0], sh[1])) return;
    }

    private boolean moor(int ox, int oz, int ux, int uz, int vx, int vz, int len, int beam) {
        Set<Long> hull = CityPortWorks.hull(ox, oz, ux, uz, vx, vz, len, beam);
        int ws = Integer.MIN_VALUE;
        for (long c : hull) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!t.wet(x, z) || !portAll.contains(c) || !reach(x, z) || taken.contains(c) || plan.street.containsKey(c) || plan.bridge.contains(c) || navalSea.contains(c) || port.channel.contains(c) || t.water(x, z) - t.ground(x, z) < 3) {
                shipWhy.merge(!t.wet(x, z) ? "land" : !portAll.contains(c) ? "not the port's water" : !reach(x, z) ? "reach" : t.water(x, z) - t.ground(x, z) < 3 ? "shallow" : "taken", 1, Integer::sum);
                return false;
            }
            // one block of open water round it (no hull against the land or a pier's side)
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + d[0], z + d[1]); if (!hull.contains(m) && (taken.contains(m) && !plan.portPiers.contains(m) || !t.wet(x + d[0], z + d[1]))) { shipWhy.merge("against something", 1, Integer::sum); return false; } }
            ws = Math.max(ws, t.water(x, z));
        }
        CityPortWorks.freighter(plan, ox, oz, ux, uz, vx, vz, ws - 1, seed ^ plan.ships.size(), len, beam);
        taken.addAll(hull);
        plan.harbour.addAll(hull);
        plan.ships.add(hull);
        return true;
    }

    /** A portal crane on the quay's edge at a shore point, its boom out over the water along the compass. */
    private void quayCrane(double[] pt) {
        int x0 = (int) pt[0], z0 = (int) pt[1];
        double[] sw = seaward(x0, z0);
        int[] v = axis(sw[0], sw[1]);
        crane27(x0, z0, -v[1], v[0], v[0], v[1]);
    }

    /** Portal cranes along both edges of a pier, every 16. */
    private void pierCranes(int[] pr) {
        int x0 = pr[0], z0 = pr[1], ux = pr[2], uz = pr[3], kw = pr[4], last = pr[5], lx = pr[6], lz = pr[8];
        for (int sg = -1; sg <= 1; sg += 2)
            for (int k = kw + 2; k + 3 <= last - 1; k += 4) crane27(x0 + ux * k + lx * sg * PIER_HALF, z0 + uz * k + lz * sg * PIER_HALF, ux, uz, lx * sg, lz * sg);
    }

    /** A portal crane at (x, z) when its legs stand on the port's paving, level and clear, and its boom and hook over open water. */
    private void crane27(int x, int z, int ux, int uz, int vx, int vz) {
        Integer lev = plan.street.get(CityPlan.cell(x, z));
        if (lev == null) return;
        for (int[] o : craneAt) if (Math.abs(o[0] - x) < CRANE_GAP && Math.abs(o[1] - z) < CRANE_GAP) return;
        for (long c : CityPortWorks.craneLegs(x, z, ux, uz, vx, vz)) {
            int lx2 = CityPlan.cellX(c), lz2 = CityPlan.cellZ(c);
            Integer ll = plan.street.get(c);
            if (ll == null || Math.abs(ll - lev) > 1 || !(plan.portQuay.contains(c) || plan.portPiers.contains(c))) return;
            for (int y = ll + 1; y <= lev + CityPortWorks.CRANE_HIGH + 2; y++) if (!free27(lx2, y, lz2)) return;
        }
        int top = lev + CityPortWorks.CRANE_HIGH;
        for (int v = -CityPortWorks.CRANE_BACK; v <= CityPortWorks.CRANE_REACH; v++) {
            int bx = x + ux + vx * v, bz = z + uz + vz * v;
            if (!reach(bx, bz)) return;
            for (int y = top + 1; y <= top + 2; y++) if (!free27(bx, y, bz)) return;
        }
        long hook = CityPortWorks.craneHook(x, z, ux, uz, vx, vz);
        int hx = CityPlan.cellX(hook), hz = CityPlan.cellZ(hook);
        if (!t.wet(hx, hz) || plan.portPiers.contains(hook)) return;
        for (int y = top - 4; y <= top; y++) if (!free27(hx, y, hz)) return;
        CityPortWorks.crane(plan, x, z, ux, uz, vx, vz, lev);
        for (long c : CityPortWorks.craneLegs(x, z, ux, uz, vx, vz)) {   // a leg on paving a block lower reaches down to it
            int ll = plan.street.get(c);
            if (ll < lev) plan.set(CityPlan.cellX(c), lev, CityPlan.cellZ(c), CityBlocks.GIRDER);
        }
        craneAt.add(new int[]{x, z});
        for (int u = 0; u <= CityPortWorks.CRANE_SPAN; u++)               // what of it stands over the water is the harbour's
            for (int v = -CityPortWorks.CRANE_BACK; v <= CityPortWorks.CRANE_REACH; v++) {
                int bx = x + ux * u + vx * v, bz = z + uz * u + vz * v;
                if (t.wet(bx, bz)) plan.harbour.add(CityPlan.cell(bx, bz));
            }
        plan.cranes++;
    }

    /**
     * The works at the water's mouth. A bay whose mouth lies in the town's reach: a breakwater from the headland nearer the town
     * out along the mouth (40 % of its width, 5 wide) with a harbour light at its head, and a light on the other headland when it
     * is in the town. An estuary: a mole along each bank of the river out into the sea (4 wide, 36 at most), a light at each head.
     */
    private void mouthWorks() {
        double ox = port.outX, oz = port.outZ, tx = -oz, tz = ox;
        int mx = port.mouthX, mz = port.mouthZ;
        int[][] heads = new int[2][];
        for (int sgn = 0; sgn < 2; sgn++) {
            double sx = sgn == 0 ? tx : -tx, sz = sgn == 0 ? tz : -tz;
            for (double s = 1; s <= 200; s += 0.5) {
                int x = (int) Math.round(mx + sx * s), z = (int) Math.round(mz + sz * s);
                if (!inside(x, z)) break;
                if (!t.wet(x, z)) { heads[sgn] = new int[]{x, z}; break; }
            }
        }
        if (port.kind == CityBays.BAY) {
            if (heads[0] == null || heads[1] == null) return;
            int near = Math.hypot(heads[0][0] - cx, heads[0][1] - cz) <= Math.hypot(heads[1][0] - cx, heads[1][1] - cz) ? 0 : 1;
            int[] a = heads[near], b = heads[1 - near];
            double width = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (reach(mx, mz)) {
                int[] u = axis(b[0] - a[0], b[1] - a[1]);
                int len = (int) Math.round(width * 0.4), lev = sea + 2, built = 0;
                int[] head = null;
                for (int k = 1; k <= len; k++) {
                    boolean row = true;
                    for (int l = -2; l <= 2 && row; l++) { int x = a[0] + u[0] * k - u[1] * l, z = a[1] + u[1] * k + u[0] * l; if (!reach(x, z) || taken.contains(CityPlan.cell(x, z)) || (!t.wet(x, z) && k > 3)) row = false; }
                    if (!row) break;
                    for (int l = -2; l <= 2; l++) {
                        int x = a[0] + u[0] * k - u[1] * l, z = a[1] + u[1] * k + u[0] * l;
                        long c = CityPlan.cell(x, z);
                        if (!t.wet(x, z)) continue;
                        for (int y = t.ground(x, z) + 1; y < lev; y++) plan.set(x, y, z, Math.abs(l) == 2 ? "minecraft:stone_bricks" : "minecraft:cobblestone");
                        plan.set(x, lev, z, "minecraft:smooth_stone");
                        plan.moles.add(c); plan.harbour.add(c); taken.add(c);
                    }
                    head = new int[]{a[0] + u[0] * k, a[1] + u[1] * k};
                    built++;
                }
                if (built >= 6) { CityPortWorks.light(plan, head[0], head[1], lev, true); plan.portLights++; plan.moleHeads++; }
            }
            if (Math.hypot(b[0] - cx, b[1] - cz) <= p.radius - 2 && !taken.contains(CityPlan.cell(b[0], b[1])) && free27(b[0], g(b[0], b[1]) + 1, b[1])) { CityPortWorks.light(plan, b[0], b[1], g(b[0], b[1]), false); plan.portLights++; }
            if (Math.hypot(a[0] - cx, a[1] - cz) <= p.radius - 2 && plan.portLights == 0 && !taken.contains(CityPlan.cell(a[0], a[1])) && free27(a[0], g(a[0], a[1]) + 1, a[1])) { CityPortWorks.light(plan, a[0], a[1], g(a[0], a[1]), true); plan.portLights++; }
            return;
        }
        // an estuary: the moles along the river's banks, out to sea
        int[] o = axis(ox, oz);
        for (int sgn = 0; sgn < 2; sgn++) {
            if (heads[sgn] == null) continue;
            int bx = heads[sgn][0], bz = heads[sgn][1];
            // the mole on the bank's line and outward of it (away from the river's middle), across the way out
            int lx = o[0] != 0 ? 0 : (bx >= mx ? 1 : -1), lz = o[0] != 0 ? (bz >= mz ? 1 : -1) : 0;
            int lev = sea + 2, built = 0;
            int[] head = null;
            for (int k = 0; k <= 36 + 12; k++) {
                boolean row = true, anyWet = false;
                for (int j = 0; j < 4 && row; j++) {
                    int x = bx + o[0] * k + lx * j, z = bz + o[1] * k + lz * j;
                    if (!t.wet(x, z)) continue;                         // the bank (its quay): the mole starts where the water does
                    anyWet = true;
                    if (!reach(x, z) || taken.contains(CityPlan.cell(x, z)) || plan.street.containsKey(CityPlan.cell(x, z))) row = false;
                }
                if (!row || built >= 36) break;
                if (!anyWet) continue;                               // still on the bank
                for (int j = 0; j < 4; j++) {
                    int x = bx + o[0] * k + lx * j, z = bz + o[1] * k + lz * j;
                    long c = CityPlan.cell(x, z);
                    if (!t.wet(x, z)) continue;
                    for (int y = t.ground(x, z) + 1; y < lev; y++) plan.set(x, y, z, j == 0 || j == 3 ? "minecraft:stone_bricks" : "minecraft:cobblestone");
                    plan.set(x, lev, z, "minecraft:smooth_stone");
                    plan.moles.add(c); plan.harbour.add(c); taken.add(c);
                }
                head = new int[]{bx + o[0] * k + lx, bz + o[1] * k + lz};
                built++;
            }
            if (built >= 6) { CityPortWorks.light(plan, head[0], head[1], lev, sgn == 0); plan.portLights++; plan.moleHeads++; }
        }
    }

    // ------------------------------------------------------------------ naval base (CITY-5)

    /*
     * Laid out in a frame on the shore: u counts inland from the last land cell (0) and is negative out over the water, v runs
     * along the shore away from the commercial pier. A dry dock (basin 11 wide, 28 long, floor 5 below the sea, altar steps, keel
     * blocks, a caisson gate at the shore, pier heads out into the water, a Create gantry crane over it), a slipway beside it (9
     * wide, ways and keel blocks, sloping 1 in 3 from the quay down into the water, a Create tower crane), a quay round both
     * heads where the base street arrives (street cells, kind 3), a breakwater out in front of them with a light at its head.
     */
    static final int DOCK_LEN = 30, DOCK_IN = 5, SLIP_V0 = 10, SLIP_V1 = 18, SLIP_HEAD = 26, APRON_U1 = 37, QUAY_V0 = -9, QUAY_V1 = 20, BW_V0 = -14, BW_V1 = 22;
    private static final int P_NONE = 0, P_BASIN = 1, P_GATE = 2, P_WALL = 3, P_SLIP = 4, P_QUAY = 5, P_BREAK = 6, P_MOUTH = 7, P_PIER = 8, P_MOOR = 9;
    /** CITY-20 (user 11-04 "希望港口能更大一点"): the quay runs on past the slipway to v 30, the base's own pier goes out from it beyond
     *  the breakwater's end (v 23..29), two mooring quays stand out in the roads (Pearl Harbor's quays off Ford Island). */
    static final int QUAY_V1_BIG = 30, PIER_V0 = 23, PIER_V1 = 29, PIER_OUT = 12, MOOR_U0 = 4, MOOR_U1 = 8;

    private boolean bigPort() {
        return !p.mut(CityParams.MUT_SMALL_PORT);
    }

    /** The base pier's last row out (0: no pier) and which mooring quays stand whole in free water within reach. */
    private int pierEnd = -999;
    private final boolean[] moorOk = {true, true};

    /** CITY-20: the pier ends cleanly at the first row it cannot have whole; a mooring quay is built whole or not at all. */
    private void portWorks() {
        pierEnd = -(nBreak + PIER_OUT);
        moorOk[0] = moorOk[1] = true;
        if (!bigPort()) { pierEnd = 0; moorOk[0] = moorOk[1] = false; return; }
        Map<Integer, Boolean> rowOk = new HashMap<>();
        boolean[] ok2 = {true, true};
        for (int[] c : footprint()) {
            int pt = c[4];
            if (pt != P_PIER && pt != P_MOOR) continue;
            long k = CityPlan.cell(c[0], c[1]);
            boolean w = sea(c[0], c[1]);
            boolean ok = !t.blocked(c[0], c[1]) && !taken.contains(k) && (w ? reach(c[0], c[1]) : pt == P_PIER && inside(c[0], c[1]));
            if (pt == P_PIER) rowOk.merge(c[2], ok, Boolean::logicalAnd);
            else if (!ok) ok2[c[3] < 0 ? 0 : 1] = false;
        }
        int u = -1;
        while (rowOk.getOrDefault(u, false)) u--;
        pierEnd = u + 1 <= -6 ? u + 1 : 0;
        moorOk[0] = ok2[0];
        moorOk[1] = ok2[1];
    }

    private int quayV1() {
        return bigPort() ? QUAY_V1_BIG : QUAY_V1;
    }
    private boolean naval, nearQuay;
    private CityPlan.Street navalStreet;
    private double nOx, nOz, nDx, nDz, nVx, nVz;
    private int nBreak, navalLev;
    /** Base ground set aside on land (streets keep off it: {@link #wet}) and base works over the water (the pier keeps off them). */
    private final CityCellSet reserved = new CityCellSet();
    private final Set<Long> navalSea = new HashSet<>();

    private int lu(int x, int z) {
        return (int) Math.round(-((x - nOx) * nDx + (z - nOz) * nDz));
    }

    private int lv(int x, int z) {
        return (int) Math.round((x - nOx) * nVx + (z - nOz) * nVz);
    }

    private int wx(double u, double v) {
        return (int) Math.round(nOx - nDx * u + nVx * v);
    }

    private int wz(double u, double v) {
        return (int) Math.round(nOz - nDz * u + nVz * v);
    }

    /** Works over the water may reach as far as the road keeps away from the city (its disc is the radius + 4). */
    private boolean reach(int x, int z) {
        return Math.hypot(x - cx, z - cz) <= p.radius + 4;
    }

    private int part(int u, int v) {
        int a = Math.abs(v);
        if (u >= 1 && u <= DOCK_LEN - 2 && a <= DOCK_IN) return P_BASIN;
        if (u == 0 && a <= DOCK_IN) return P_GATE;
        if (a <= DOCK_IN + 2 && u >= -4 && u <= DOCK_LEN) return u < 0 && a <= DOCK_IN ? P_MOUTH : P_WALL;   // the dock's mouth: water, dredged where the shore juts out
        if (v >= SLIP_V0 && v <= SLIP_V1 && u >= -(nBreak - 4) && u <= SLIP_HEAD) return P_SLIP;
        if (u >= 0 && u <= APRON_U1 && v >= QUAY_V0 && v <= quayV1()) return P_QUAY;
        if (u >= -nBreak - 2 && u <= -nBreak && v >= BW_V0 && v <= BW_V1) return P_BREAK;
        if (u > -nBreak && u <= -1 && v >= BW_V0 && v <= BW_V0 + 2) return P_BREAK;
        if (bigPort() && u <= -1 && u >= pierEnd && v >= PIER_V0 && v <= PIER_V1) return P_PIER;
        if (bigPort() && u <= -(nBreak + MOOR_U0) && u >= -(nBreak + MOOR_U1) && (v >= -12 && v <= -8 && moorOk[0] || v >= 4 && v <= 8 && moorOk[1])) return P_MOOR;
        return P_NONE;
    }

    /** Every cell of the base's bounding box with its part: {x, z, u, v, part}. */
    private List<int[]> footprint() {
        List<int[]> out = new ArrayList<>();
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (int u : new int[]{-nBreak - MOOR_U1 - 2, APRON_U1 + 1})
            for (int v : new int[]{BW_V0 - 1, quayV1() + 3}) { int x = wx(u, v), z = wz(u, v); x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z); }
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                int u = lu(x, z), v = lv(x, z), pt = part(u, v);
                if (pt != P_NONE) out.add(new int[]{x, z, u, v, pt});
            }
        return out;
    }

    /**
     * Finds the base: shore points along the coast either side of the line from the centre to the nearest sea (where the
     * commercial pier goes), the first whose ground suits a dock (dry, free, low and even enough). Sets its ground aside.
     */
    private boolean navalSite() {
        int[] w = nearestSea();
        if (w == null) return false;
        double ddx = w[0] - cx, ddz = w[1] - cz, dl = Math.hypot(ddx, ddz);
        if (dl < 1) return false;
        ddx /= dl; ddz /= dl;
        double nx = -ddz, nz = ddx;
        for (int s : new int[]{30, -30, 36, -36, 42, -42, 24, -24, 48, -48}) {
            double px = w[0] + nx * s, pz = w[1] + nz * s;
            int ox = 0, oz = 0;
            boolean land = false, shore = false;
            for (int k = -50; k <= 30 && !shore; k++) {
                int x = (int) Math.round(px + ddx * k), z = (int) Math.round(pz + ddz * k);
                if (!sea(x, z)) { land = true; ox = x; oz = z; } else if (land) shore = true;
            }
            if (!shore || !inside(ox, oz)) continue;
            int sg = s > 0 ? 1 : -1;
            nDx = ddx; nDz = ddz; nVx = nx * sg; nVz = nz * sg;
            // the shore is not straight: the dock moves inland until its basin is dry ground all across
            for (int k = 0; k <= 6; k++) {
                nOx = ox - ddx * k; nOz = oz - ddz * k;
                boolean dry = true;
                for (int u = 1; u <= 3 && dry; u++) for (int v = -DOCK_IN; v <= DOCK_IN; v++) if (sea(wx(u, v), wz(u, v))) { dry = false; break; }
                if (dry) break;
            }
            nBreak = 8;
            for (int b = 12; b > 8; b--) if (reach(wx(-b - 2, BW_V1), wz(-b - 2, BW_V1))) { nBreak = b; break; }
            if (siteOk()) {
                portWorks();
                for (int[] c : footprint()) {
                    long k = CityPlan.cell(c[0], c[1]);
                    if (c[4] == P_BREAK) continue;
                    if (c[4] == P_PIER || c[4] == P_MOOR) {         // CITY-20: best-effort works out in the water: only what is free and in reach
                        boolean wet0 = sea(c[0], c[1]);
                        if (t.blocked(c[0], c[1]) || taken.contains(k) || (wet0 ? !reach(c[0], c[1]) : c[4] == P_MOOR || !inside(c[0], c[1]))) continue;
                    }
                    if (sea(c[0], c[1])) navalSea.add(k); else { reserved.add(k); taken.add(k); plan.naval.add(k); }
                }
                naval = true;
                plan.log.add("naval base site at " + Math.round(nOx) + "," + Math.round(nOz) + " (" + (s > 0 ? "+" : "") + s + " along the shore)");
                return true;
            }
        }
        plan.log.add("naval base: no site on the shore");
        return false;
    }

    /** The water comes up to the dock's mouth: within four cells of the gate on the dock's axis. */
    private boolean mouthWet() {
        for (int j = 1; j <= 4; j++) if (sea(wx(-j, 0), wz(-j, 0))) return true;
        return false;
    }

    private boolean siteOk() {
        List<Integer> grounds = new ArrayList<>();
        int landCells = 0, all = 0;
        for (int[] c : footprint()) {
            int x = c[0], z = c[1], u = c[2], pt = c[4];
            if (pt == P_BREAK || pt == P_PIER || pt == P_MOOR) continue;
            all++;
            boolean water = sea(x, z);
            if (t.blocked(x, z) || taken.contains(CityPlan.cell(x, z))) return false;
            if (water ? !reach(x, z) : !inside(x, z)) return false;
            if ((pt == P_BASIN || (pt == P_WALL && u >= DOCK_LEN - 1)) && water) return false;   // the dock is dug in dry land
            if (!water && u >= 0) { grounds.add(t.ground(x, z)); landCells++; }
        }
        if (landCells < all * 7 / 10) return false;
        // the dock's mouth and the slipway's foot stand in the water
        if (!mouthWet()) return false;
        if (!sea(wx(-(nBreak - 4), (SLIP_V0 + SLIP_V1) / 2), wz(-(nBreak - 4), (SLIP_V0 + SLIP_V1) / 2))) return false;
        java.util.Collections.sort(grounds);
        int lo = grounds.get(0), hi = grounds.get(grounds.size() - 1), mid = grounds.get(grounds.size() / 2);
        return hi - lo <= 9 && mid >= sea + 1 && mid <= sea + 9;
    }

    /**
     * The base street from the main street to the quay behind the dock and slipway heads; the quay takes the level the street
     * arrives at. No street that reaches the quay: the ground is given back and there is no base.
     */
    private void navalStreet(CityPlan.Street main, int hw) {
        double vm = (QUAY_V0 + QUAY_V1) / 2.0;
        double ex = nOx - nDx * (APRON_U1 + 9) + nVx * vm, ez = nOz - nDz * (APRON_U1 + 9) + nVz * vm;   // a way inland of the quay
        double ax = nOx - nDx * (APRON_U1 + 1) + nVx * vm, az = nOz - nDz * (APRON_U1 + 1) + nVz * vm;   // next to the quay
        int i = nearest(main, ex, ez);
        double hx = ex - main.x[i], hz = ez - main.z[i], hl = Math.hypot(hx, hz), off = hw + p.pavement;
        CityPlan.Street laid = null;
        if (hl > 2 * off) {
            List<double[]> raw = new ArrayList<>();
            raw.add(new double[]{main.x[i], main.z[i]});
            List<double[]> g2 = grow(main.x[i] + hx / hl * off, main.z[i] + hz / hl * off, Math.atan2(hz, hx), ex, ez, 40, null);
            double[] last = g2.get(g2.size() - 1);
            if (Math.hypot(last[0] - ex, last[1] - ez) < 1) {
                raw.addAll(g2);
                int steps = (int) Math.ceil(Math.hypot(ax - ex, az - ez) / 2);
                for (int k = 1; k <= steps; k++) raw.add(new double[]{ex + (ax - ex) * k / steps, ez + (az - ez) * k / steps});
                // its width may brush the base ground beside the quay (paved later as quay); it is still not paved over it (lay)
                nearQuay = true;
                CityPlan.Street st = street(1, raw, main.level[i]);
                nearQuay = false;
                if (st != null) st = clip(st, hw);
                if (st != null && lay(st, hw)) laid = plan.streets.get(plan.streets.size() - 1);
            }
        }
        // the quay's level: that of the street cells along it (the first, in footprint order)
        Integer lev = null;
        if (laid != null)
            for (int[] c : footprint()) {
                if (c[4] != P_QUAY || c[2] != APRON_U1 || sea(c[0], c[1])) continue;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    long m = CityPlan.cell(c[0] + d[0], c[1] + d[1]);
                    if (!reserved.contains(m) && plan.street.containsKey(m)) { lev = plan.street.get(m); break; }
                }
                if (lev != null) break;
            }
        if (lev == null || lev <= sea || lev - sea > 9) {
            plan.log.add("naval base: " + (laid == null ? "no street reaches its quay" : "its street arrives " + (lev == null ? "beside" : (lev - sea) + " above the sea") + ", not at the quay") + "; ground given back");
            taken.removeAll(reserved);
            reserved.clear();
            navalSea.clear();
            naval = false;
            navalStreet = laid;                    // a street laid all the same keeps its houses
            return;
        }
        navalStreet = laid;
        navalLev = lev;
    }

    /** Builds the base on the ground set aside (after the commercial harbour, which keeps off it). */
    private void navalBuild() {
        int lev = navalLev, fl = sea - 5;
        boolean open = p.mut(CityParams.MUT_DOCK_OPEN);
        plan.dockFloor = fl;
        plan.navalLevel = lev;
        for (int[] c : footprint()) {
            int x = c[0], z = c[1], u = c[2], v = c[3], pt = c[4];
            long k = CityPlan.cell(x, z);
            boolean water = sea(x, z);
            int ground = t.ground(x, z);
            if (pt == P_BREAK) continue;
            if (!water && !reserved.contains(k)) continue;
            if (water && !navalSea.contains(k)) continue;
            if (pt == P_GATE && open) {                          // test mutation: no caisson, the gate row dug out like the basin
                for (int y = fl + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                if (water) plan.harbour.add(k);
                taken.add(k);
                continue;
            }
            if (pt == P_MOUTH) {                                 // dredged down to three below the sea where the shore juts into the mouth
                if (!water) for (int y = sea - 3; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                taken.add(k);
                continue;
            }
            switch (pt) {
                case P_BASIN: {
                    int a = Math.abs(v), top = a == DOCK_IN ? fl + 3 : a == DOCK_IN - 1 ? fl + 1 : fl;   // altar steps along the sides
                    for (int y = fl; y <= top; y++) plan.set(x, y, z, y == top ? "minecraft:smooth_stone" : "minecraft:stone_bricks");
                    for (int y = top + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                    if (v == 0 && u % 3 == 1 && u >= 3 && u <= DOCK_LEN - 4) plan.set(x, fl + 1, z, "minecraft:polished_andesite");   // keel blocks
                    plan.dock.add(k);
                    break;
                }
                case P_GATE:                                     // the caisson that keeps the sea out
                    for (int y = Math.min(fl, ground + 1); y < lev; y++) plan.set(x, y, z, "minecraft:deepslate_tiles");
                    plan.set(x, lev, z, "minecraft:dark_oak_planks");
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                    break;
                case P_WALL:
                    for (int y = water ? ground + 1 : Math.min(fl, ground + 1); y < lev; y++) plan.set(x, y, z, water && y < sea ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                    plan.set(x, lev, z, "minecraft:polished_andesite");
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                    if (Math.abs(v) == DOCK_IN + 1 && Math.floorMod(u, 6) == 3) plan.set(x, lev + 1, z, "minecraft:andesite_wall");   // bollards
                    break;
                case P_PIER: {                                   // CITY-20: concrete on piles, bollards along both sides, lamps
                    boolean side = v == PIER_V0 || v == PIER_V1;
                    if (water) {
                        if (side ? Math.floorMod(u, 4) == 0 : Math.floorMod(u, 4) == 0 && Math.floorMod(v - PIER_V0, 3) == 0)
                            for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                    } else for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                    plan.set(x, lev, z, "minecraft:smooth_stone");
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                    if (side && Math.floorMod(u, 5) == 0) plan.set(x, lev + 1, z, "minecraft:andesite_wall");
                    if (side && Math.floorMod(u, 10) == 5) { plan.set(x, lev + 1, z, "minecraft:andesite_wall"); plan.set(x, lev + 2, z, "minecraft:lantern[hanging=false]"); }
                    if (!plan.street.containsKey(k)) { putStreet(k, lev); plan.kinds.putValue(k, 3); }
                    plan.navalPier.add(k);
                    break;
                }
                case P_MOOR: {                                   // CITY-20: a mooring quay out in the roads, a little over the water
                    if (!water) continue;
                    for (int y = ground + 1; y <= sea; y++) plan.set(x, y, z, y < sea - 1 ? "minecraft:stone_bricks" : "minecraft:smooth_stone");
                    plan.set(x, sea + 1, z, "minecraft:smooth_stone");
                    int mu = -(nBreak + MOOR_U0), mv = v < 0 ? -12 : 4;
                    if ((u == mu || u == mu - 4) && (v == mv || v == mv + 4)) plan.set(x, sea + 2, z, "minecraft:andesite_wall");
                    plan.moorings.add(k);
                    plan.harbour.add(k);
                    h.put(k, sea + 1);
                    fixed.put(k, sea + 1);
                    taken.add(k);
                    continue;
                }
                case P_SLIP: {
                    int ys = Math.min(lev, sea + 1 + Math.floorDiv(u, 3));
                    if (water && ys <= ground) break;            // below the sea bed: the slipway has ended
                    for (int y = ground + 1; y < ys; y++) plan.set(x, y, z, water && y < sea ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                    plan.set(x, ys, z, v == SLIP_V0 + 2 || v == SLIP_V1 - 2 ? "minecraft:spruce_planks" : "minecraft:smooth_stone");   // the ways
                    if (!water) for (int y = ys + 1; y <= Math.max(ground, ys) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                    if (v == (SLIP_V0 + SLIP_V1) / 2 && u >= 2 && Math.floorMod(u, 3) == 0) plan.set(x, ys + 1, z, "minecraft:spruce_slab[type=bottom]");   // keel blocks
                    plan.slipway.add(k);
                    break;
                }
                default: {                                       // quay
                    for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, water && y < sea ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                    plan.set(x, lev, z, pick(x, z, "minecraft:stone_bricks", "minecraft:polished_andesite", "minecraft:stone_bricks"));
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                    if (!plan.street.containsKey(k)) { putStreet(k, lev); plan.kinds.putValue(k, 3); }
                }
            }
            if (water) plan.harbour.add(k);
            int hl = pt == P_SLIP ? Math.min(lev, sea + 1 + Math.floorDiv(u, 3)) : lev;
            h.put(k, hl);
            fixed.put(k, hl);
            taken.add(k);
        }
        // the breakwater: rubble from the sea bed, a walk just above the water, a parapet on the outer side, a light at the head
        for (int[] c : footprint()) {
            if (c[4] != P_BREAK) continue;
            int x = c[0], z = c[1], u = c[2], v = c[3];
            long k = CityPlan.cell(x, z);
            if (!sea(x, z) || !reach(x, z) || t.blocked(x, z) || plan.harbour.contains(k) || plan.street.containsKey(k)) continue;
            int ground = t.ground(x, z);
            for (int y = ground + 1; y <= sea; y++) plan.set(x, y, z, pick(x * 7 + y, z, "minecraft:cobblestone", "minecraft:andesite", "minecraft:stone", "minecraft:mossy_cobblestone"));
            plan.set(x, sea + 1, z, "minecraft:stone_bricks");
            if (u == -nBreak - 2 || (v == BW_V0 && u > -nBreak)) plan.set(x, sea + 2, z, "minecraft:stone_brick_wall");
            plan.harbour.add(k);
            plan.breakwater.add(k);
        }
        int lx = wx(-nBreak - 1, BW_V1), lz = wz(-nBreak - 1, BW_V1);
        if (plan.breakwater.contains(CityPlan.cell(lx, lz))) {
            for (int y = sea + 2; y <= sea + 4; y++) plan.set(lx, y, lz, "minecraft:stone_bricks");
            plan.set(lx, sea + 5, lz, "minecraft:lantern[hanging=false]");
        }
        // a Create gantry crane over the dock (girder legs on the quay either side, a beam across, pulley, rope, magnet)
        int gu = DOCK_LEN / 2;
        for (int sgn = -1; sgn <= 1; sgn += 2) for (int y = lev + 1; y <= lev + 10; y++) plan.set(wx(gu, sgn * (DOCK_IN + 3)), y, wz(gu, sgn * (DOCK_IN + 3)), CityBlocks.GIRDER);
        for (int v = -(DOCK_IN + 3); v <= DOCK_IN + 3; v++) plan.set(wx(gu, v), lev + 11, wz(gu, v), CityBlocks.GIRDER);
        plan.set(wx(gu, 0), lev + 10, wz(gu, 0), CityBlocks.PULLEY);
        for (int y = lev + 4; y <= lev + 9; y++) plan.set(wx(gu, 0), y, wz(gu, 0), CityBlocks.ROPE);
        plan.set(wx(gu, 0), lev + 3, wz(gu, 0), CityBlocks.MAGNET);
        // a Create tower crane beside the slipway, its arm out over the ways
        int tu = 6, mx = wx(tu, SLIP_V1 + 2), mz = wz(tu, SLIP_V1 + 2), sm = (SLIP_V0 + SLIP_V1) / 2;
        for (int y = lev + 1; y <= lev + 14; y++) plan.set(mx, y, mz, CityBlocks.GIRDER);
        for (int v = SLIP_V0; v <= SLIP_V1 + 1; v++) plan.set(wx(tu, v), lev + 14, wz(tu, v), CityBlocks.GIRDER);
        plan.set(wx(tu, sm), lev + 13, wz(tu, sm), CityBlocks.PULLEY);
        for (int y = lev + 7; y <= lev + 12; y++) plan.set(wx(tu, sm), y, wz(tu, sm), CityBlocks.ROPE);
        plan.set(wx(tu, sm), lev + 6, wz(tu, sm), CityBlocks.MAGNET);
        plan.log.add("naval base: dry dock " + plan.dock.size() + " cells, slipway " + plan.slipway.size() + ", breakwater " + plan.breakwater.size() + ", quay at " + (lev - sea) + " above the sea"
                + ", pier " + plan.navalPier.size() + ", moorings " + plan.moorings.size());
    }

    // ------------------------------------------------------------------ lots and houses

    // ------------------------------------------------------------------ CITY-7 landmarks and infrastructure

    /** Landmarks still to place: a church by the square, a park near the centre, two tram stops, factories on the outskirts. */
    private int churches = 1, parks = 1, tramStops = 2, factories = 2, factoriesWanted = 2;
    /**
     * CITY-38 (v44; user 11-13 "研究一下怎么做 ... 高层建筑"; research A6 21-22): the high buildings still to place - the capital 4,
     * a big town (radius 150 and more) 1, the rest none - on the main street near the square, round the capital's square and on its
     * avenues, in the middle of the town (towerReach).
     */
    private int towers;
    private final Map<String, Integer> LMWHY = new java.util.TreeMap<>(), LOTWHY = new java.util.TreeMap<>();
    // During lot retries only occupancy and elevations change. The street
    // reservations, span decks and water mask are already final. Cache one
    // prefix row at a time for the repeated rejection diagnostics.
    private int[][] waterRows;
    private boolean fitsWater(int[] r) {
        int half = p.radius + ENTRY_SLACK, n = half * 2 + 1;
        int lo = r[1] - cz + half, hi = r[3] - cz + half;
        if (lo < 0 || hi >= n || r[0] - cx < -half || r[2] - cx > half || p.radius > 1024) {
            for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++) if (!inside(x, z) || wet(x, z)) return true;
            return false;
        }
        if (waterRows == null) waterRows = new int[n][];
        for (int x = r[0]; x <= r[2]; x++) {
            int i = x - cx + half;
            int[] row = waterRows[i];
            if (row == null) {
                row = waterRows[i] = new int[n + 1];
                for (int j = 0; j < n; j++) {
                    int z = cz - half + j;
                    row[j + 1] = row[j] + (!inside(x, z) || wet(x, z) ? 1 : 0);
                }
            }
            if (row[hi + 1] != row[lo]) return true;
        }
        return false;
    }

    /**
     * CITY-7 (user 11-03 "没有地标建筑教堂 公园之类的 功能性建筑电车站 电车轨道 工厂"): the template a lot at sample i of this street
     * should try first, or null for an ordinary house.
     */
    private String landmark(CityPlan.Street st, int i, boolean main, boolean harbour, int centre, boolean infill) {
        // CITY-19 (user 11-04 "参考二战珍珠港再来点建筑和设施"): the streets round a naval base make its district - the base's own
        // buildings come first there (its own street is mostly taken by the dock and the slipway's ground)
        if (navyLeft > 0 && naval && !p.mut(CityParams.MUT_NO_NAVY_YARD) && huntR == 0 && Math.hypot(st.x[i] - nOx, st.z[i] - nOz) < NAVY_REACH) return navyPick();
        if (p.mut(CityParams.MUT_NO_LANDMARKS) || harbour) return null;
        double r = Math.hypot(st.x[i] - cx, st.z[i] - cz) / p.radius;
        if (huntR > 0) return churches > 0 && r < huntR ? CityHouses.ofKind(rng, "church") : null;
        if (grandHunt) return grandFor(st, i, main, r);              // CITY-42
        if (grand && towers > 0 && r < 0.45 && towerRoom(st.x[i], st.z[i])) return towerPick();   // CITY-38: round the square, on the avenues
        if (main) {
            int off = centre >= 0 ? Math.abs(i - centre) : 999;
            int pr = plazaReach();                                  // CITY-24: the round square's
            // CITY-46 (v51): the first stop further out (to pr + 48) when there is no room for it by the square (the bay's stretch to
            // pr + 24 was all side streets' mouths, 4 wider, and the big buildings laid first: no stop at all)
            if (tramStops == 2 && off > pr + 2 && off < pr + (p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) ? 48 : 24)) return CityHouses.ofKind(rng, "tram");
            if (tramStops == 1 && off > pr + 30) return CityHouses.ofKind(rng, "tram");
            if (towers > 0 && off > pr + 4 && r < towerReach() && towerRoom(st.x[i], st.z[i])) return towerPick();   // CITY-38: near the middle
            if (churches > 0 && off > pr + 2 && off < pr + 50) return CityHouses.ofKind(rng, "church");
            if (!infill) return null;
        }
        // CITY-46 (v51): a town's high building on a street near the middle too, in the houses' own pass (the main street's frontage
        // taken by the big buildings, the infill pass found every lot near the middle built: mc-coast had none); its middle within
        // the middle 0.65 of the town
        if (!main && !infill && !grand && p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) && towers > 0 && r < towerReach() - 0.05 && towerRoom(st.x[i], st.z[i])) return towerPick();
        // CITY-8 (real hills and rivers leave little room on the main street): on the second pass, anywhere suitable, the missing
        // kinds taking turns along the street (a church that fits nowhere does not keep the small tram stop from trying)
        List<String> due = new ArrayList<>();
        if (infill && churches > 0 && r < 0.6) due.add("church");
        if (infill && tramStops > 0 && r < 0.5) due.add("tram");
        if (infill && towers > 0 && r < towerReach() && towerRoom(st.x[i], st.z[i])) due.add("tower");   // CITY-38
        if (parks > 0 && r < (infill ? 0.75 : 0.6)) due.add("park");
        if (factories > 0 && r > (infill ? 0.4 : 0.5) && (districts == null || infill
                || districts.at((int)st.x[i], (int)st.z[i], false) == District.WORKS)) due.add("industry");
        if (due.isEmpty()) return null;
        String kind = due.get(Math.floorMod(i / 2, due.size()));
        return kind.equals("tower") ? towerPick() : CityHouses.ofKind(rng, kind);   // CITY-38: a manner not yet in the town
    }

    /** CITY-38 (research A6 22): a high building at least TOWER_APART from the others placed. */
    static final int TOWER_APART = 40;

    /** CITY-38: a high building of a manner the town has none of yet (CityTowers.MANNERS), any once it has them all. */
    private String towerPick() {
        List<CityTemplates.Template> all = CityTemplates.kind("tower"), fresh = new ArrayList<>();
        for (CityTemplates.Template t : all) {
            String manner = t.name.substring(0, t.name.lastIndexOf('.'));
            boolean used = false;
            String token = ":" + manner + ".";
            for (CityPlan.House h : plan.houses) if (h.type.contains(token)) { used = true; break; }
            if (!used) fresh.add(t);
        }
        List<CityTemplates.Template> from = fresh.isEmpty() ? all : fresh;
        return CityHouses.type(from.get(rng.nextInt(from.size())));
    }

    /** CITY-38: how far out (of the radius) a high building may stand: the capital's round its square, a town's on its main street. */
    private double towerReach() {
        return p.capital ? 0.45 : 0.6;
    }

    private boolean towerRoom(double x, double z) {
        for (CityPlan.House h : plan.houses)
            if (h.type.contains(":tower.") && Math.hypot((h.rect[0] + h.rect[2]) / 2.0 - x, (h.rect[1] + h.rect[3]) / 2.0 - z) < TOWER_APART) return false;
        return true;
    }

    /**
     * CITY-42 (v48; user 11-16 "可能还需要你做几个百货商场之类的 类似于斯大林格勒战役"): the big buildings still to place (CityGrand) -
     * the capital the department store on a corner of its main street, two stores, four blocks of flats and a mill; a town of
     * GRAND_TOWN_RADIUS and more a store, two blocks and a mill - in a pass of lots of their own before the houses' (grandHunt).
     */
    private int univLeft, deptLeft, blockLeft, millLeft;
    /** CITY-44 (v49): the showpieces still to place (CityArt) - the capital's Gothic store and two Houses of Specialists, a big town's one; every big town a theatre, a cathedral and an elevator. */
    private int gothicLeft, theatreLeft, specLeft, soborLeft, elevLeft;
    /** CITY-46 (v51): further out (of the radius) the theatre and cathedral may stand in the hunt's second pass. */
    private double showReach;
    private boolean grandHunt;
    /** The side of the street the lots are being laid on now (lots(): -1 or 1; a lot's u runs toward the street's start on 1, away on -1). */
    private int lotSide = 1;
    private final Map<String, Integer> GRANDWHY = new java.util.TreeMap<>();
    public static final int GRAND_TOWN_RADIUS = 150, GRAND_APART = 40, GRAND_SAME_APART = 90;
    /** CITY-42: how far out (of the radius) the stores and the blocks stand: the capital's rings are too close for them within half. */
    public static final double GRAND_REACH = 0.7;

    /**
     * CITY-42: the big building a lot at sample i of this street should be, or null: the department store at a lot just past a
     * crossing (the lots run from the street's start: the corner meets the street crossed behind it) on the main street within
     * GRAND_REACH of the radius, in the hand that rounds that corner; the other store on any street within GRAND_REACH; the blocks
     * of flats within GRAND_REACH + 0.05; the mill from 0.4 out to 0.9, by the water or 0.6 and more out. Each GRAND_APART from
     * the others, GRAND_SAME_APART from one of its own kind. (The capital's rings within half its radius leave no frontage of 26
     * and more: its big buildings stand in the grid round them.)
     */
    private String grandFor(CityPlan.Street st, int i, boolean main, double r) {
        double x = st.x[i], z = st.z[i];
        if (univLeft > 0 && main && r < GRAND_REACH && (p.mut(CityParams.MUT_GRAND_NO_CORNER) || afterCrossing(st, i)) && grandRoom(CityGrand.UNIVERMAG, x, z))
            return grandType(CityGrand.UNIVERMAG + (lotSide > 0 || p.mut(CityParams.MUT_GRAND_NO_CORNER) ? ".left" : ".right"));
        if (gothicLeft > 0 && main && r < GRAND_REACH && grandRoom(CityArt.GOTHIC, x, z)) return grandType(CityArt.GOTHIC + ".mur");   // CITY-44
        if (deptLeft > 0 && r < GRAND_REACH && grandRoom(CityGrand.DEPT, x, z)) return grandType(CityGrand.DEPT + ".ribbon");
        boolean war = p.version >= 50 && (p.capital || plan.region != null && plan.region.age == CityRegion.Age.DECLINE) && !p.mut(CityParams.MUT_NO_RUINS);   // CITY-45: the capital's ruins and squares
        boolean hollow = p.version >= 50;                        // v50: the showpieces with no solid mass a blast's repair takes for ground
        if (theatreLeft > 0 && r < GRAND_REACH + showReach && grandRoom(CityArt.THEATRE, x, z)) return grandType(CityArt.THEATRE + (war ? ".square" : hollow ? ".portico.attic" : ".portico"));
        if (blockLeft > 0 && r < GRAND_REACH + 0.05 && grandRoom(CityGrand.BLOCK, x, z))
            return grandType(war && blockLeft == 4 ? CityRuins.RUIN + "." + CityGrand.BLOCK + ".pavlov.3" : CityGrand.BLOCK + (blockLeft % 2 == 0 ? ".pavlov.3" : ".pavlov.2"));
        if (soborLeft > 0 && r < GRAND_REACH + 0.1 + showReach && grandRoom(CityArt.SOBOR, x, z)) return grandType(CityArt.SOBOR + (war ? ".square" : hollow ? ".kazan.vault" : ".kazan"));
        if (specLeft > 0 && r < GRAND_REACH + 0.1 && grandRoom(CityArt.SPEC, x, z)) return grandType(CityArt.SPEC + (specLeft % 2 == 0 ? ".specialists.3" : ".specialists.2"));
        if (millLeft > 0 && r > 0.4 && r < 0.9 && (r > 0.6 || waterNear(x, z, 40)) && grandRoom(CityGrand.MILL, x, z))
            return grandType((war ? CityRuins.RUIN + "." : "") + CityGrand.MILL + ".gerhardt");
        if (elevLeft > 0 && r > 0.45 && r < 0.95 && (r > 0.65 || waterNear(x, z, 40)) && grandRoom(CityArt.ELEVATOR, x, z)) return grandType(CityArt.ELEVATOR + (hollow ? ".grain.low" : ".grain"));
        return null;
    }

    /** CITY-42/44: every kind of big building (CityGrand's, CityArt's). */
    static final String[] GRAND_KINDS = java.util.stream.Stream.concat(java.util.stream.Stream.concat(java.util.Arrays.stream(CityGrand.KINDS), java.util.Arrays.stream(CityArt.KINDS)), java.util.stream.Stream.of(CityRuins.RUIN)).toArray(String[]::new);

    private static String grandType(String name) {
        for (String k : GRAND_KINDS)
            for (CityTemplates.Template t : CityTemplates.kind(k)) if (t.name.equals(name)) return CityHouses.type(t);
        throw new IllegalStateException("no template " + name);
    }

    private int grandCount(String kind) {
        int n = 0;
        for (CityPlan.House h : plan.houses) if (h.type.contains(":" + kind + ".")) n++;
        return n;
    }

    /** CITY-42: GRAND_APART from every big building placed, GRAND_SAME_APART from one of the same kind. */
    private boolean grandRoom(String kind, double x, double z) {
        for (CityPlan.House h : plan.houses) {
            String k = null;
            for (String g : GRAND_KINDS) if (h.type.contains(":" + g + ".")) k = g;
            if (k == null) continue;
            double d = Math.hypot((h.rect[0] + h.rect[2]) / 2.0 - x, (h.rect[1] + h.rect[3]) / 2.0 - z);
            if (d < GRAND_APART || k.equals(kind) && d < GRAND_SAME_APART) return false;
        }
        return true;
    }

    /** CITY-42: water (a river's, the sea's) within {@code reach} of x, z. */
    private boolean waterNear(double x, double z, int reach) {
        for (int dx = -reach; dx <= reach; dx += 4)
            for (int dz = -reach; dz <= reach; dz += 4) {
                int qx = (int) Math.round(x) + dx, qz = (int) Math.round(z) + dz;
                if (dx * dx + dz * dz <= reach * reach && inside(qx, qz) && water(qx, qz)) return true;
            }
        return false;
    }

    /**
     * CITY-42: a street crossed just behind sample i on the side the lots are laid (a street's cell beyond this street's pavement,
     * one to four samples back): the lot at i, its near edge there, stands on the corner.
     */
    private boolean afterCrossing(CityPlan.Street st, int i) {
        double nx = -st.dz[i] * lotSide, nz = st.dx[i] * lotSide, off = half(st, p.streetHalf) + p.pavement + 4;
        for (int k = 1; k <= 4 && i - k >= 0; k++) {
            int j = i - k;
            if (plan.street.containsKey(CityPlan.cell((int) Math.round(st.x[j] + nx * off), (int) Math.round(st.z[j] + nz * off)))) return true;
        }
        return false;
    }

    /**
     * CITY-42: the department store's rounded corner on a street: beyond the lot's side at the corner (u = -1 .. -3 for ".left", w ..
     * w + 2 for ".right"), a street's cell on all of the corner's rows but one.
     */
    private boolean univermagCorner(int[] r, int facing, String type) {
        boolean left = type.endsWith(".left");
        CityHouses.Local l = new CityHouses.Local(r, facing, 0);
        int rows = 0;
        for (int v = 0; v < CityGrand.U_R; v++) {
            boolean on = false;
            for (int k = 1; k <= 3 && !on; k++) {
                int u = left ? -k : l.w - 1 + k;
                if (plan.street.containsKey(CityPlan.cell(l.x(u, v), l.z(u, v)))) on = true;
            }
            if (on) rows++;
        }
        return rows >= CityGrand.U_R - 1;
    }

    private void placed(String type) {
        switch (CityHouses.kindOf(type)) {
            case "church": churches--; break;
            case "park": if (p.version < 53 || parks > 0) parks--; break;
            case "tram": tramStops--; break;
            case "industry": factories--; break;
            case "tower": towers--; break;                         // CITY-38
            case CityGrand.UNIVERMAG: univLeft--; break;           // CITY-42
            case CityGrand.DEPT: deptLeft--; break;
            case CityGrand.BLOCK: blockLeft--; break;
            case CityGrand.MILL: millLeft--; break;
            case CityArt.GOTHIC: gothicLeft--; break;             // CITY-44
            case CityArt.THEATRE: theatreLeft--; break;
            case CityArt.SPEC: specLeft--; break;
            case CityArt.SOBOR: soborLeft--; break;
            case CityArt.ELEVATOR: elevLeft--; break;
            case CityRuins.RUIN:                                   // CITY-45: a ruin stands for the building it was
                String was = CityRuins.was(CityHouses.template(type).name);
                if (CityGrand.MILL.equals(was)) millLeft--;
                else if (CityGrand.BLOCK.equals(was)) blockLeft--;
                break;
            case "navy": navyLeft--; navyUsed.add(CityHouses.template(type).name); break;
            default:
        }
    }

    /** Double track with the original pavement lights. Record the old overhead runs for migration only. */
    private int tram(CityPlan.Street st, int hw) {
        hw = half(st, hw);                                       // CITY-32
        int rails = 0;
        for (int i = 2; i < st.n() - 2; i++) {
            boolean alongX = Math.abs(st.dx[i]) > 0.97, alongZ = Math.abs(st.dz[i]) > 0.97;
            if (!alongX && !alongZ) continue;
            for (int side = -1; side <= 1; side += 2) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * 2 * side), z = (int) Math.round(st.z[i] + st.dx[i] * 2 * side);
                long c = CityPlan.cell(x, z);
                Integer lev = plan.street.get(c);
                if (lev == null || plan.kinds.value(c) != 0) continue;
                String now = plan.get(x, lev + 1, z);
                if (now != null && !CityPlan.AIR.equals(now)) continue;
                plan.set(x, lev + 1, z, "minecraft:rail[shape=" + (alongX ? "east_west" : "north_south") + "]");
                for (int y = lev + 2; y <= lev + 7; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, CityPlan.AIR);
                plan.formerTramLink(x, lev + 7, z, alongX);
                rails++;
            }
            if (i % 12 != 6) continue;
            int lev0 = st.level[i];
            if (poleAtDoor(st, i, hw + p.pavement, lev0)) continue;   // CITY-15: no pole right before a door
            if (!spanHeld(st, i, hw + p.pavement, lev0)) continue;    // Keep original paired lamp positions.
            for (int l = -(hw + p.pavement); l <= hw + p.pavement; l++) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * l), z = (int) Math.round(st.z[i] + st.dx[i] * l);
                if (Math.abs(l) == hw + p.pavement) {
                    long c = CityPlan.cell(x, z);
                    if (plan.kinds.value(c) == null || plan.kinds.value(c) != 1 || inMouth(st, i, Integer.signum(l), hw + p.pavement)) continue;
                    if (plan.get(x, lev0 + 1, z) != null && !CityPlan.AIR.equals(plan.get(x, lev0 + 1, z))) continue;
                    for (int y = lev0 + 1; y <= lev0 + 8; y++) plan.set(x, y, z, "minecraft:polished_blackstone_wall");
                    plan.set(x, lev0 + 9, z, "minecraft:lantern[hanging=false]");
                } else if (plan.street.containsKey(CityPlan.cell(x, z))) {
                    plan.formerTramLink(x, lev0 + 8, z, !alongX);
                }
            }
        }
        return rails;
    }

    /**
     * Street corners and the last gaps along the pavements (user 11-03 "路边和街角的小细节"): ground just beyond a pavement that no
     * lot took is paved at the pavement's level and furnished - plane trees with a bench, advertising columns, red post boxes,
     * cast-iron bollards, flower tubs, bicycles against a rack, a street-name post - instead of left as grass.
     */
    /** CITY-26: the ground beyond a pavement corners() paved (on the water's edge the embankment takes it, when nothing stands on it). */
    private final Set<Long> cornerPaved = new HashSet<>();

    private int corners(int hw) {
        int placed = 0;
        Set<Long> done = new HashSet<>();
        for (CityPlan.Street st : plan.streets)
            for (int i = 3; i < st.n() - 3; i++)
                for (int side = -1; side <= 1; side += 2)
                    for (int deep = 0; deep < 3; deep++) {
                        double off = half(st, hw) + p.pavement + 1;      // CITY-32: beyond the main street's wider pavement
                        int x = (int) Math.round(st.x[i] - st.dz[i] * side * (off + deep)), z = (int) Math.round(st.z[i] + st.dx[i] * side * (off + deep));
                        long c = CityPlan.cell(x, z);
                        if (!done.add(c) || plan.street.containsKey(c) || lots.contains(c) || taken.contains(c) || !inside(x, z) || wet(x, z)) continue;
                        int lev = st.level[i], ground = g(x, z);
                        if (Math.abs(ground - lev) > 1) continue;
                        for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                        plan.set(x, lev, z, pick(x, z, "minecraft:polished_andesite", "minecraft:polished_andesite", "minecraft:andesite", "minecraft:stone_bricks"));
                        for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
                        h.put(c, lev); fixed.put(c, lev); taken.add(c);
                        cornerPaved.add(c);
                        if (deep != 0) continue;
                        // CITY-26: on the water's edge no furniture (the embankment's parapet goes there)
                        boolean edge = false;
                        for (int[] d : CityAngled.STEP) { long m = CityPlan.cell(x + d[0], z + d[1]); if (t.wet(x + d[0], z + d[1]) && !plan.ponds.contains(m) && !spanDeck.contains(m)) edge = true; }
                        if (edge && !p.mut(CityParams.MUT_OPEN_SHORES)) continue;
                        // one piece of street furniture every few cells, chosen by position (stable across re-plans)
                        long hsh = (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
                        hsh ^= hsh >>> 29;
                        int k = (int) Math.floorMod(hsh, 9);
                        int y = lev + 1;
                        switch (k) {
                            case 0:   // advertising column (aanplakzuil)
                                plan.set(x, y, z, "minecraft:polished_andesite");
                                plan.set(x, y + 1, z, pick(x, z, "minecraft:green_terracotta", "minecraft:yellow_terracotta", "minecraft:white_terracotta"));
                                plan.set(x, y + 2, z, pick(z, x, "minecraft:red_terracotta", "minecraft:light_blue_terracotta", "minecraft:white_terracotta"));
                                plan.set(x, y + 3, z, "minecraft:dark_oak_slab[type=bottom]");
                                break;
                            case 1:   // red post box
                                plan.set(x, y, z, "minecraft:red_concrete");
                                plan.set(x, y + 1, z, "minecraft:red_nether_brick_slab[type=bottom]");
                                break;
                            case 2:   // plane tree
                                if (deep == 0) { tree(x, y, z); placed++; }
                                break;
                            case 3:   // bench
                                plan.set(x, y, z, "minecraft:spruce_stairs[facing=" + compass(-st.dz[i] * side, st.dx[i] * side) + ",half=bottom]");
                                break;
                            case 4:   // flower tub
                                plan.set(x, y, z, "minecraft:flowering_azalea");
                                break;
                            case 5:   // bollards
                                plan.set(x, y, z, "minecraft:mud_brick_wall");
                                break;
                            case 6:   // PTT telephone booth
                                plan.set(x, y, z, "minecraft:red_stained_glass");
                                plan.set(x, y + 1, z, "minecraft:red_stained_glass");
                                plan.set(x, y + 2, z, "minecraft:red_nether_brick_slab[type=bottom]");
                                break;
                            case 7:   // bicycle rack
                                plan.set(x, y, z, "minecraft:iron_bars");
                                break;
                            default:
                        }
                        if (k != 8) placed++;
                    }
        return placed;
    }

    /** A street tree of the town's kind (CITY-12). */
    private void tree(int x, int y, int z) {
        tree(x, y, z, treeMain);
    }

    private void tree(int x, int y, int z, int kind) {
        CityTrees.tree(plan, x, y, z, kind, c -> { int qx = CityPlan.cellX(c), qz = CityPlan.cellZ(c); return !lots.contains(c) && !t.blocked(qx, qz) && inside(qx, qz) && !(t.wet(qx, qz) && !plan.ponds.contains(c)); });
    }



    // ------------------------------------------------------------------ CITY-8 bridges where streets meet a river

    /** Deck level of every cell of a bridge corridor (the street's width and a parapet each side), and the bridges themselves. */
    private final Map<Long, Integer> spanLevel = new HashMap<>();
    /** CITY-8: quay works placed once the streets and lots are final (cranes must not end up over a carriageway). */
    private final List<Runnable> later = new ArrayList<>();
    private final CityCellSet spanDeck = new CityCellSet();
    private final List<int[]> spans = new ArrayList<>();   // {x0, z0, ux, uz, length, level}

    /**
     * A street heading (a multiple of 90 degrees) from (x, z) that meets water: the dry point beyond it within bridgeSpan of water,
     * with the corridor reserved as a bridge at the near bank's level; null when there is none, the far bank is outside the town,
     * the town has its bridges (3, at least 40 apart), or this is the sea (no far bank).
     */
    /** CITY-26 (user 11-05 "有河有水你直接搭桥就是了"): bridges a town may build over its water (3 before). */
    static final int SPANS = 8;
    /** Two blocks of open air plus soffit and paving. */
    private static final int DECK = 4;

    /** Rounding, overlapping lateral samples and junctions can pull the final pavement below
     * the profile. Raise affected approach cells before the street reachability pass. */
    private void deckApproaches(CityRoadCells cells) {
        for (int pos = 0; pos < cells.size(); pos++) {
            int id = cells.order[pos];
            long c = cells.key(id);
            if (!cells.live[id] || !spanDeck.contains(c) || streetLevels.containsKey(c)) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!t.channel(x, z)) continue;
            int floor = t.water(x, z) + DECK;
            if (cells.level[id] < floor) {
                cells.level[id] = floor;
                cells.push(id);
            }
        }
        while (!cells.empty()) {
            int id = cells.pop();
            long c = cells.key(id);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), floor = cells.level[id] - 1;
            for (int[] d : CityAngled.STEP) {
                long key = CityPlan.cell(x + d[0], z + d[1]);
                int m = cells.find(key);
                if (m < 0 || cells.level[m] >= floor || streetLevels.containsKey(key)) continue;
                cells.level[m] = floor;
                cells.push(m);
            }
        }
    }

    private double[] span(double x, double z, double ang) {
        if (p.mut(CityParams.MUT_NO_WATERFRONT) || spans.size() >= SPANS) return null;
        int ux = (int) Math.round(Math.cos(ang)), uz = (int) Math.round(Math.sin(ang));
        int w = p.streetHalf + p.pavement;
        int bx = (int) Math.round(x), bz = (int) Math.round(z);
        for (int[] sp : spans) if (Math.hypot(sp[0] - bx, sp[1] - bz) < 40) return null;
        int lev = g(bx, bz);
        boolean wetSeen = false;
        for (int k = 1; k <= p.bridgeSpan + 2 * w + 4; k++) {
            int ax = bx + ux * k, az = bz + uz * k;
            if (!inside(ax, az)) return null;
            boolean wetHere = false;
            for (int l = -w; l <= w && !wetHere; l++) if (t.wet(ax - uz * l, az + ux * l) && !plan.ponds.contains(CityPlan.cell(ax - uz * l, az + ux * l))) wetHere = true;
            if (wetHere) { wetSeen = true; continue; }
            if (!wetSeen) continue;
            // dry across the whole width for a street's width beyond the bank: land
            boolean dry = true;
            for (int kk = k; kk <= k + w && dry; kk++)
                for (int l = -w; l <= w && dry; l++) { int qx = bx + ux * kk - uz * l, qz = bz + uz * kk + ux * l; if (!inside(qx, qz) || wet(qx, qz)) dry = false; }
            if (!dry) return null;
            int far = g(bx + ux * (k + w), bz + uz * (k + w));
            if (Math.abs(far - lev) > (k + w) / 4) lev = Math.max(lev, far);   // the deck at the higher bank, ramps on land
            if (p.version >= 55) {
                for (int kk = 0; kk <= k + w; kk++)
                    for (int l = -w - 1; l <= w + 1; l++) {
                        int qx = bx + ux * kk - uz * l, qz = bz + uz * kk + ux * l;
                        if (t.channel(qx, qz)) lev = Math.max(lev, t.water(qx, qz) + DECK);
                    }
                if (lev - Math.min(g(bx, bz), far) > p.streetCut) return null;
            }
            for (int kk = 0; kk <= k + w; kk++)
                for (int l = -w - 1; l <= w + 1; l++) {
                    int qx = bx + ux * kk - uz * l, qz = bz + uz * kk + ux * l;
                    if (t.wet(qx, qz) && !plan.ponds.contains(CityPlan.cell(qx, qz))) { spanLevel.put(CityPlan.cell(qx, qz), lev); if (Math.abs(l) <= w) spanDeck.add(CityPlan.cell(qx, qz)); }
                }
            spans.add(new int[]{bx, bz, ux, uz, k + w, lev});
            plan.log.add("bridge over the water at " + bx + "," + bz + ", " + (k + w) + " long");
            return new double[]{bx + ux * (k + w), bz + uz * (k + w)};
        }
        return null;
    }

    /**
     * CITY-8: a steel bascule bridge (Koninginnebrug type): two stone piers either side of a steel opening span with dark
     * riveted girders and iron railings, a tower with its counterweight over each pier, and a keeper's house with a copper roof by
     * the bank at each end.
     */
    private void bascule(int[] sp, int firstWet) {
        int w = p.streetHalf + p.pavement;
        int bx = sp[0], bz = sp[1], ux = sp[2], uz = sp[3], len = sp[4];
        int lastWet = firstWet;
        for (int k = firstWet; k <= len; k++) if (spanLevel.containsKey(CityPlan.cell(bx + ux * k, bz + uz * k))) lastWet = k;
        int mid = (firstWet + lastWet) / 2, p0 = mid - 5, p1 = mid + 5;
        for (int k = firstWet; k <= lastWet; k++)
            for (int l = -w - 1; l <= w + 1; l++) {
                int x = bx + ux * k - uz * l, z = bz + uz * k + ux * l;
                long c = CityPlan.cell(x, z);
                if (!spanLevel.containsKey(c)) continue;
                int dl = plan.street.containsKey(c) ? plan.street.get(c) : spanLevel.get(c);
                boolean steel = k > p0 + 1 && k < p1 - 1;
                if (Math.abs(l) == w + 1) plan.set(x, dl + 1, z, steel ? "minecraft:iron_bars" : "minecraft:stone_brick_wall");
                else plan.set(x, dl - 1, z, steel ? "minecraft:polished_blackstone" : "minecraft:stone_bricks");
                if ((k == p0 || k == p0 + 1 || k == p1 || k == p1 - 1) && !t.channel(x, z))       // the piers under the opening span
                    for (int y = t.ground(x, z) + 1; y < dl - 1; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                if ((k == p0 + 1 || k == p1 - 1) && Math.abs(l) == w + 1) {    // towers with the counterweight beam across
                    for (int y = dl + 1; y <= dl + 7; y++) plan.set(x, y, z, "minecraft:polished_blackstone_wall");
                    plan.set(x, dl + 8, z, "minecraft:copper_block");
                }
                if ((k == p0 + 1 || k == p1 - 1) && Math.abs(l) <= w) plan.set(x, dl + 7, z, "minecraft:polished_blackstone");
            }
        // keeper's houses on the banks beside the bridge ends
        for (int end : new int[]{firstWet - 2, lastWet + 3})
            for (int side = -1; side <= 1; side += 2) {
                int l0 = side * (w + 3);
                boolean ok = true;
                for (int dk = 0; dk < 3 && ok; dk++) for (int dl = 0; dl < 3 && ok; dl++) { int x = bx + ux * (end + dk - 1) - uz * (l0 + side * dl), z = bz + uz * (end + dk - 1) + ux * (l0 + side * dl); long c = CityPlan.cell(x, z); if (t.wet(x, z) || taken.contains(c) || plan.street.containsKey(c) || !inside(x, z)) ok = false; }
                if (!ok) continue;
                int ref = sp[5];
                for (int dk = 0; dk < 3; dk++)
                    for (int dl = 0; dl < 3; dl++) {
                        int x = bx + ux * (end + dk - 1) - uz * (l0 + side * dl), z = bz + uz * (end + dk - 1) + ux * (l0 + side * dl);
                        long c = CityPlan.cell(x, z);
                        for (int y = g(x, z) + 1; y < ref; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                        plan.set(x, ref, z, "minecraft:polished_andesite");
                        boolean edge = dk != 1 || dl != 1;
                        plan.set(x, ref + 1, z, edge ? "minecraft:bricks" : CityPlan.AIR);
                        plan.set(x, ref + 2, z, edge ? (dk == 1 || dl == 1 ? "minecraft:glass_pane" : "minecraft:bricks") : CityPlan.AIR);
                        plan.set(x, ref + 3, z, dk == 1 && dl == 1 ? "minecraft:copper_block" : "minecraft:waxed_oxidized_cut_copper_slab[type=bottom]");
                        taken.add(c); h.put(c, ref); fixed.put(c, ref);
                    }
            }
        plan.log.add("bascule bridge, opening span " + (p1 - p0) + " wide");
    }

    /** The bridges' masonry once their streets are laid: stone under the deck, piers every 8 with arches, parapets with lamps. */
    private void spanBridges() {
        int w = p.streetHalf + p.pavement;
        for (int[] sp : spans) {
            int bx = sp[0], bz = sp[1], ux = sp[2], uz = sp[3], len = sp[4];
            int firstWet = -1;
            for (int k = 0; k <= len; k++) {
                for (int l = -w - 1; l <= w + 1; l++) {
                    int x = bx + ux * k - uz * l, z = bz + uz * k + ux * l;
                    long c = CityPlan.cell(x, z);
                    if (!spanLevel.containsKey(c)) continue;
                    if (firstWet < 0) firstWet = k;
                    Integer lev = plan.street.get(c);
                    int dl = lev != null ? lev : spanLevel.get(c);
                    plan.harbour.add(c);
                    plan.bridge.add(c);
                    if (Math.abs(l) == w + 1) {                       // parapet over the water
                        if (plan.street.containsKey(c)) continue;      // not on another street (a random world's bridge end walled a carriageway off)
                        plan.set(x, dl, z, "minecraft:stone_bricks");
                        plan.set(x, dl + 1, z, Math.floorMod(k, 8) == 4 ? "minecraft:stone_bricks" : "minecraft:stone_brick_wall");
                        if (Math.floorMod(k, 8) == 4) plan.set(x, dl + 2, z, "minecraft:lantern[hanging=false]");
                        continue;
                    }
                    if (lev == null) continue;
                    // the street laid its surface at the deck; under it a stone deck, the water below stays open
                    for (int y = t.water(x, z) + 1; y < lev - 1; y++) if (plan.get(x, y, z) != null && !CityPlan.AIR.equals(plan.get(x, y, z))) plan.set(x, y, z, CityPlan.AIR);
                    plan.set(x, lev - 1, z, "minecraft:stone_bricks");
                }
            }
            if (firstWet < 0) continue;
            if (spans.indexOf(sp) % 2 == 1 && len >= 20) { bascule(sp, firstWet); continue; }
            for (int k = firstWet + 4; k < len - 2; k += 8)
                for (int l = -w - 1; l <= w + 1; l++)
                    for (int dk = 0; dk < 2; dk++) {
                        int x = bx + ux * (k + dk) - uz * l, z = bz + uz * (k + dk) + ux * l;
                        long c = CityPlan.cell(x, z);
                        if (!spanLevel.containsKey(c) || t.channel(x, z)) continue;
                        // the deck stands where the street was laid (its profile may part from the corridor's planned level)
                        int dl = plan.street.containsKey(c) ? plan.street.get(c) : spanLevel.get(c);
                        for (int y = t.ground(x, z) + 1; y < dl - 1; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                        int ax = x + ux * (dk == 0 ? -1 : 1), az = z + uz * (dk == 0 ? -1 : 1);
                        long ac = CityPlan.cell(ax, az);
                        int al = plan.street.containsKey(ac) ? plan.street.get(ac) : dl;
                        if (spanLevel.containsKey(ac) && al - 2 > t.water(ax, az)) plan.set(ax, al - 2, az, "minecraft:stone_brick_stairs[facing=" + compass(ux * (dk == 0 ? 1 : -1), uz * (dk == 0 ? 1 : -1)) + ",half=top]");
                    }
        }
    }

    // ------------------------------------------------------------------ CITY-8 river towns: built along the river

    /**
     * User 11-03 "我不是很喜欢这种正交风格 如果是平原山地还能接受 但是这种河流的话更好的是依河而建 目前这样很像是刷出来的": a town on a
     * river is laid out from the river, not from the compass: a quay street (kade) along each bank at a fixed distance from the
     * water, following its bends; lanes from it inland, square to the water; back streets joining the lanes' ends, parallel to the
     * river; bridges across where the river runs square to an axis; the houses stepped along the winding streets. Plains, hills
     * and the sea front keep the grid.
     */
    private boolean riverTown;
    /** Distance (chamfer, blocks) to the nearest river or sea column over the town's square; 0 on the water. */
    private float[] wdist;
    private int wdr, wdn;

    private float[] chamfer(boolean[] zero) {
        int n = wdn;
        float[] d = new float[n * n];
        final float far = 1e6f, d1 = 1f, d2 = 1.4142f;
        for (int k = 0; k < d.length; k++) d[k] = zero[k] ? 0 : far;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int k = i * n + j;
                float v = d[k];
                if (v == 0) continue;
                if (i > 0) { v = Math.min(v, d[k - n] + d1); if (j > 0) v = Math.min(v, d[k - n - 1] + d2); if (j < n - 1) v = Math.min(v, d[k - n + 1] + d2); }
                if (j > 0) v = Math.min(v, d[k - 1] + d1);
                d[k] = v;
            }
        for (int i = n - 1; i >= 0; i--)
            for (int j = n - 1; j >= 0; j--) {
                int k = i * n + j;
                float v = d[k];
                if (v == 0) continue;
                if (i < n - 1) { v = Math.min(v, d[k + n] + d1); if (j < n - 1) v = Math.min(v, d[k + n + 1] + d2); if (j > 0) v = Math.min(v, d[k + n - 1] + d2); }
                if (j < n - 1) v = Math.min(v, d[k + 1] + d1);
                d[k] = v;
            }
        return d;
    }

    /**
     * The water distance field, and whether this is a river town: open water (puddles aside) covers 2 % of the town and comes
     * within 0.6 of its radius of the centre, and it is narrow - a bridge spans it (almost no water lies more than half a bridge
     * from the land; the sea does).
     */
    private void waterDistance() {
        wdr = p.radius + ENTRY_SLACK + 20;
        wdn = 2 * wdr + 1;
        boolean[] wat = new boolean[wdn * wdn], land = new boolean[wdn * wdn];
        for (int i = 0; i < wdn; i++)
            for (int j = 0; j < wdn; j++) { boolean b = water(cx - wdr + i, cz - wdr + j); wat[i * wdn + j] = b; land[i * wdn + j] = !b; }
        wdist = chamfer(wat);
        if (p.mut(CityParams.MUT_NO_WATERFRONT)) return;
        float[] into = chamfer(land);
        int n = 0, wide = 0;
        double near = Double.MAX_VALUE;
        for (int i = 0; i < wdn; i++)
            for (int j = 0; j < wdn; j++) {
                double r = Math.hypot(i - wdr, j - wdr);
                if (r > p.radius || !wat[i * wdn + j]) continue;
                n++;
                near = Math.min(near, r);
                if (into[i * wdn + j] > p.bridgeSpan / 2.0 + 1) wide++;
            }
        riverTown = n >= 0.02 * Math.PI * p.radius * p.radius && wide <= n / 20 && near <= 0.6 * p.radius;   // a river at the edge of a hill town: the grid
        seaTown = wide >= 100 && near <= 0.8 * p.radius;
        if (n > 0) plan.log.add((riverTown ? "river town" : "not a river town") + " (water " + n + " columns, " + wide + " wide, nearest " + (int) near + ")");
    }

    private boolean seaTown;

    private int kind() {
        return kind;
    }

    /**
     * CITY-11 the kind's works (CITY-14: and on the sea the lighthouse), a trading town's tower and spire, a fortress town's fort ruin on
     * the high ground at its edge and its tower, a market town's group of mills and tower, an industrial town's gasworks and its
     * two more factories. The tower, lighthouse and chimney stand 40 and more: the town is known by them from afar.
     */
    private void identityWorks(int hw) {
        if (seaTown) placeSpecial(4, hw);                     // CITY-14: every town on the sea its lighthouse (first: it needs the shore)
        switch (kind) {
            case CityIdentity.FORTRESS: fort(); townTower(hw); break;
            case CityIdentity.MARKET:                         // its mills out on the rim
                for (int m = 0; m < 2; m++) {
                    edgeMills = true;
                    // CITY-46 (v51): one with no room on the rim stands a little further in (the streets wider: the estuary's third
                    // mill found the rim's ground taken by them)
                    if (!placeSpecial(1, hw) && p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS)) { edgeMills = false; placeSpecial(1, hw); }
                }
                edgeMills = false;
                townTower(hw);
                break;
            case CityIdentity.INDUSTRY: placeSpecial(5, hw); factories += 2; factoriesWanted += 2; break;
            default: townTower(hw);
        }
    }

    /** CITY-11 round 2: the fort ruin's middle, level and gate side (a compass unit toward the town); its ground with the open ground round it. */
    private int fortX, fortZ, fortGs, fortNx, fortNz;
    private final CityCellSet fortZone = new CityCellSet();

    /**
     * CITY-11 round 2 (user 11-03 "这个要塞城最好不要把城围起来 在城外的山上或者高处有个要塞建筑"): a fortress town is not walled in;
     * the ruin of its old star fort stands on the high ground at its edge. Before the streets: the highest site at the rim (its
     * ditch reaching within 4 of the edge) where the star and its ditch fit inside, dry and free, their ground within 24 (the main
     * street's way in from the road and on through the centre left clear); its ground and the open ground round it then count as
     * water to the town (no street, lot or garden on it). Beyond the town's disc the roads' ground begins (CampaignRoads keeps
     * them 4 out of it), so the fort stays inside, at the rim.
     */
    /** The fort's site: its ground within this (it follows the slope, CityFort.SHAVE), its middle this far in from the edge at most. */
    static final int FORT_RELIEF = 24, FORT_IN = 40;
    private void fortSite(double entry) {
        double best = -1e9;
        int bx = 0, bz = 0, bgs = 0;
        for (int x = cx - p.radius; x <= cx + p.radius; x += 3)
            for (int z = cz - p.radius; z <= cz + p.radius; z += 3) {
                double d = Math.hypot(x - cx, z - cz);
                if (d < p.radius - FORT_IN || d > p.radius - CityFort.A) continue;
                double a = Math.atan2(z - cz, x - cx);
                if (turn(a, entry) < Math.toRadians(60) || turn(a, entry + Math.PI) < Math.toRadians(40)) continue;
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                long sum = 0;
                boolean ok = true;
                double far = 0;
                for (int[] o : CityFort.FOOT) {
                    int qx = x + o[0], qz = z + o[1];
                    double dq = Math.hypot(qx - cx, qz - cz);
                    far = Math.max(far, dq);
                    if (dq > p.radius - 1 || t.wet(qx, qz) || t.blocked(qx, qz) || nearAirport(qx, qz)) { ok = false; break; }
                    if (!CityFort.in(o[0], o[1])) continue;
                    int gr = t.ground(qx, qz);
                    lo = Math.min(lo, gr); hi = Math.max(hi, gr); sum += gr;
                    if (hi - lo > FORT_RELIEF) { ok = false; break; }
                }
                if (!ok || far < p.radius - 4) continue;              // out at the rim: its ditch within 4 of the town's edge
                double mean = sum / (double) CityFort.STAR.size(), score = mean - 0.5 * (hi - lo);
                if (score > best) { best = score; bx = x; bz = z; bgs = (int) Math.round(mean); }
            }
        if (best == -1e9) { plan.log.add("no site for the fort ruin"); return; }
        fortX = bx; fortZ = bz; fortGs = bgs;
        double vx = cx - bx, vz = cz - bz;
        if (Math.abs(vx) >= Math.abs(vz)) { fortNx = vx > 0 ? 1 : -1; fortNz = 0; } else { fortNx = 0; fortNz = vz > 0 ? 1 : -1; }
        for (int[] o : CityFort.ZONE) fortZone.add(CityPlan.cell(bx + o[0], bz + o[1]));
    }

    /** CITY-17: the station's site (null: none) and its ground, kept from the streets until it is built (like the fort's). */
    private CityStation station;
    private final CityCellSet stationZone = new CityCellSet();

    /**
     * CITY-17 (user 11-03 "城市也要增加一个必定有的建筑 火车站" / "铁路 差不多就在公路附近"): every town's terminus, sited before
     * the streets. Its track runs on a compass axis out to the town's edge (the outer end 2 past the rim), parallel to the way the
     * road comes in where it can be (the line leaves beside the road), 16 or more off the main street's line through the centre and
     * clear of the plaza; the building on the side toward that line. Each candidate's ground: dry, free, within the town (the line's
     * corridor up to 3 past the rim), its platform level the median ground of the platform and building, every column within
     * {@code STATION_CUT} below and {@code STATION_FILL} above. Best: the axis nearest the road's way in, then the least earthwork,
     * then nearest the main street. Tried again on any axis, then with deeper cuts, before the town goes without one.
     */
    static final int STATION_CUT = 9, STATION_FILL = 6;
    private void stationSite(double entry) {
        if (p.mut(CityParams.MUT_NO_STATION)) return;
        double ex = Math.cos(entry), ez = Math.sin(entry);
        for (int pass = 0; pass < 3 && station == null; pass++) {
            double best = Double.MAX_VALUE;
            CityStation pick = null;
            int cut = pass < 2 ? STATION_CUT : STATION_CUT + 6, fill = pass < 2 ? STATION_FILL : STATION_FILL + 3;
            for (int[] u : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                double align = u[0] * ex + u[1] * ez;
                if (pass == 0 && align < 0.6) continue;              // first: the line leaves where the road comes in
                int px = -u[1], pz = u[0];
                for (int c = -(p.radius - 24); c <= p.radius - 24; c += 2) {
                    if (Math.abs(c) < 16) continue;                     // clear of the main street's line (and the road's way in)
                    int s = c > 0 ? -1 : 1;                             // the building toward the main street
                    double along = Math.sqrt((double) p.radius * p.radius - (double) c * c);
                    int aOuter = (int) Math.round(along) + 2;
                    int ox = cx + u[0] * (aOuter - CityStation.LENGTH) + px * c, oz = cz + u[1] * (aOuter - CityStation.LENGTH) + pz * c;
                    CityStation st = new CityStation(ox, oz, u[0], u[1], px * s, pz * s, 0);
                    // ground: dry, free, inside; the platform level from the platform's and building's ground
                    List<Integer> lv = new ArrayList<>();
                    boolean ok = true;
                    for (int a = CityStation.A_MIN; a <= CityStation.LENGTH && ok; a++)
                        for (int b = CityStation.B_MIN; b <= CityStation.B_MAX && ok; b++) {
                            if (!CityStation.in(a, b)) continue;
                            int x = st.x(a, b), z = st.z(a, b);
                            double d = Math.hypot(x - cx, z - cz), off = Math.abs((x - cx) * ez - (z - cz) * ex);
                            boolean corridor = a > CityStation.WIDE_END;
                            if (d > p.radius + (corridor ? 3 : 0) || t.wet(x, z) || t.blocked(x, z) || fortZone.contains(CityPlan.cell(x, z)) || airportZone.contains(CityPlan.cell(x, z))
                                    || d < p.plaza + 14 || off < 12) { ok = false; break; }
                            if (!corridor && b >= 2) lv.add(t.ground(x, z));
                        }
                    if (!ok || lv.isEmpty()) continue;
                    java.util.Collections.sort(lv);
                    int f = lv.get(lv.size() / 2) + 1;
                    double work = 0;
                    for (int a = CityStation.A_MIN; a <= CityStation.LENGTH && ok; a++)
                        for (int b = CityStation.B_MIN; b <= CityStation.B_MAX && ok; b++) {
                            if (!CityStation.in(a, b)) continue;
                            int gr = t.ground(st.x(a, b), st.z(a, b)), top = a >= 0 && b >= -1 && b <= 1 ? f - 3 : f - 1;
                            if (gr - top > cut || top - gr > fill) ok = false;
                            work += Math.abs(gr - top);
                        }
                    if (!ok) continue;
                    double score = (1 - align) * 4000 + work + Math.abs(c) * 2;
                    if (score < best) { best = score; pick = new CityStation(ox, oz, u[0], u[1], px * s, pz * s, f); }
                }
            }
            station = pick;
        }
        if (station == null) { plan.log.add("no site for the station"); return; }
        stationZone.addAll(station.zone());
        freightSite();                                           // CITY-28: a great port's freight junction beside it
    }

    /** CITY-17: the station built on its site (after the streets, before the houses), a paved path from its forecourt to a street. */
    private void station() {
        if (station == null) return;
        CityStation.Built b = station.build(plan, (x, z) -> t.ground(x, z));
        for (Map.Entry<Long, Integer> e : b.surface.entrySet()) { taken.add(e.getKey()); h.put(e.getKey(), e.getValue()); fixed.put(e.getKey(), e.getValue()); }
        // the shortest way over free ground from the forecourt's edge to a street, paved with even steps toward the street's level
        Map<Long, Long> from = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        q.add(b.doorOut);
        from.put(b.doorOut, b.doorOut);
        long end = Long.MIN_VALUE;
        while (!q.isEmpty() && end == Long.MIN_VALUE) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : CityAngled.STEP) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                if (from.containsKey(m)) continue;
                if (plan.street.containsKey(m)) { from.put(m, c); end = m; break; }
                if (stationZone.contains(m) || airportZone.contains(m) || fortZone.contains(m) || !inside(x + d[0], z + d[1]) || t.wet(x + d[0], z + d[1]) || t.blocked(x + d[0], z + d[1]) || taken.contains(m) || lots.contains(m) || from.size() > 6000) continue;   // CITY-21 §11: not over the airport's ground (built after it)
                from.put(m, c);
                q.add(m);
            }
        }
        int path = 0;
        if (end != Long.MIN_VALUE) {
            List<Long> cells = new ArrayList<>();
            for (long c = from.get(end); c != b.doorOut; c = from.get(c)) cells.add(c);   // street side first
            java.util.Collections.reverse(cells);                                        // forecourt side first
            int lev = station.floor - 1, street = plan.street.get(end), n = cells.size();
            for (int k = 0; k < n; k++) {
                int left = n - k;   // cells still to go to the street
                int want = lev + Integer.signum(street - lev) * Math.max(0, Math.abs(street - lev) - (left - 1));
                lev = Math.abs(want - lev) > 1 ? lev + Integer.signum(want - lev) : want;
                pave(cells.get(k), lev);
            }
            path = n;
        }
        plan.station = station;
        plan.log.add("station at " + (station.ox - cx) + "," + (station.oz - cz) + " heading " + station.ux + "," + station.uz + ", platform level " + station.floor + ", path " + (end == Long.MIN_VALUE ? "none" : path) + " to a street");
    }

    // ------------------------------------------------------------------ two-level quay and marina (CITY-29)

    /** The lower quay's depth from the water (tenths of a block, as portDist); stairs about this far apart along the shore. */
    static final int LOWER_DEEP = 85, STAIR_EVERY = 24, WALL_MIN = 3;
    private final Map<String, Integer> marinaWhy = new java.util.TreeMap<>(), stairWhy = new java.util.TreeMap<>();

    /**
     * CITY-29 (user 11-05 "两层码头"): the upper quay: the quay's columns more than LOWER_DEEP from the water, at the level of the
     * street they meet (the nearest, carried in over the quay), ramped one a column where they meet the streets; only where it
     * stands WALL_MIN and more over the lower quay (sea + 2), and as a whole of 24 columns and more. Their levels are set in
     * {@code quay}. Empty: one level, the ramp.
     */
    private Set<Long> upperQuay(Map<Long, int[]> quay) {
        Map<Long, int[]> up = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (long c : quay.keySet()) {
            Integer pd = portDist.get(c);
            if (pd == null || pd <= LOWER_DEEP) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                Integer sl = plan.street.get(m);
                if (sl != null && !quay.containsKey(m) && !up.containsKey(c)) { up.put(c, new int[]{0, sl}); q.add(c); }
            }
        }
        while (!q.isEmpty()) {                                    // the nearest street's level, carried in
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                Integer pd = portDist.get(m);
                if (!quay.containsKey(m) || up.containsKey(m) || pd == null || pd <= LOWER_DEEP) continue;
                up.put(m, new int[]{0, up.get(c)[1]});
                q.add(m);
            }
        }
        rampJoins(up);                                            // one a column where it meets the streets
        up.values().removeIf(v -> v[1] - (sea + 2) < WALL_MIN);
        // whole parts of 24 and more
        Set<Long> out = new HashSet<>(), seen = new HashSet<>();
        for (long c0 : up.keySet()) {
            if (!seen.add(c0)) continue;
            List<Long> comp = new ArrayList<>();
            q.add(c0);
            while (!q.isEmpty()) {
                long c = q.poll();
                comp.add(c);
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + d[0], z + d[1]); if (up.containsKey(m) && seen.add(m)) q.add(m); }
            }
            if (comp.size() >= 24) out.addAll(comp);
        }
        for (long c : out) quay.get(c)[1] = up.get(c)[1];
        return out;
    }

    /**
     * CITY-29: stairs down the wall, about every STAIR_EVERY along the shore: from an upper column at the wall's top (the stair's
     * head, no railing) one column wide straight out toward the water, a step of one a column, to the lower quay; its two sides
     * solid masonry with a railing (taken out of the quay). Sets the steps' levels in {@code quay}; the heads and the sides
     * (column -> the step's level beside it) into the two collections.
     */
    private void quayStairs(Map<Long, int[]> quay, Set<Long> upper, Set<Long> stairTop, Map<Long, Integer> stairSide) {
        List<int[]> at = new ArrayList<>();
        List<Long> heads = new ArrayList<>(upper);
        java.util.Collections.sort(heads);
        for (long w : heads) {
            int wx = CityPlan.cellX(w), wz = CityPlan.cellZ(w), top = quay.get(w)[1], steps = top - (sea + 2);
            boolean near = false;
            for (int[] o : at) if (Math.abs(o[0] - wx) + Math.abs(o[1] - wz) < STAIR_EVERY) near = true;
            if (near || steps < 2) continue;
            for (int[] v : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int[] lv0 = quay.get(CityPlan.cell(wx + v[0], wz + v[1]));
                if (lv0 == null || upper.contains(CityPlan.cell(wx + v[0], wz + v[1])) || lv0[1] != sea + 2) continue;   // the wall's foot that way
                int ux = -v[1], uz = v[0];
                String why = null;
                for (int i = 1; i <= steps && why == null; i++) {
                    int sx = wx + v[0] * i, sz = wz + v[1] * i;
                    long sc = CityPlan.cell(sx, sz);
                    int[] lv = quay.get(sc);
                    if (lv == null || upper.contains(sc) || t.wet(sx, sz) || lv[1] != sea + 2 || plan.quayStairs.contains(sc)) why = "step " + i + (lv == null ? " off the quay" : upper.contains(sc) ? " upper" : t.wet(sx, sz) ? " water" : " level " + (lv[1] - sea));
                    if (i == steps) {                                     // the lower quay the stair comes down to: the way along it goes round its foot
                        for (int sg = -1; sg <= 1 && why == null; sg += 2) {
                            long side = CityPlan.cell(sx + ux * sg, sz + uz * sg);
                            int[] ls = quay.get(side);
                            if (ls == null || upper.contains(side) || ls[1] != sea + 2 || t.wet(sx + ux * sg, sz + uz * sg)) why = "foot";
                        }
                        break;
                    }
                    for (int sg = -1; sg <= 1 && why == null; sg += 2) {
                        long side = CityPlan.cell(sx + ux * sg, sz + uz * sg);
                        if (!quay.containsKey(side) || upper.contains(side) || plan.quayStairs.contains(side) || t.wet(sx + ux * sg, sz + uz * sg)) why = "side";
                    }
                }
                for (int sg = -1; sg <= 1 && why == null; sg += 2) if (!upper.contains(CityPlan.cell(wx + ux * sg, wz + uz * sg))) why = "head";   // the head in the wall
                if (why != null) { stairWhy.merge(why, 1, Integer::sum); continue; }
                for (int i = 1; i < steps; i++) {
                    int sx = wx + v[0] * i, sz = wz + v[1] * i;
                    quay.get(CityPlan.cell(sx, sz))[1] = top - i;
                    plan.quayStairs.add(CityPlan.cell(sx, sz));
                    for (int sg = -1; sg <= 1; sg += 2) {
                        long side = CityPlan.cell(sx + ux * sg, sz + uz * sg);
                        quay.remove(side);
                        stairSide.put(side, top - i);
                    }
                }
                stairTop.add(w);
                at.add(new int[]{wx, wz});
                plan.stairs++;
                break;
            }
        }
    }

    /** CITY-29: the quay's columns a walker reaches from the town's streets (steps of one over the quay's levels). */
    private Set<Long> quayReach(Map<Long, int[]> quay) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (long c : quay.keySet()) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lv = quay.get(c)[1];
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Integer sl = plan.street.get(CityPlan.cell(x + d[0], z + d[1]));
                if (sl != null && !quay.containsKey(CityPlan.cell(x + d[0], z + d[1])) && Math.abs(sl - lv) <= 1 && seen.add(c)) { q.add(c); break; }
            }
        }
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lv = quay.get(c)[1];
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                int[] lm = quay.get(m);
                if (lm != null && Math.abs(lm[1] - lv) <= 1 && seen.add(m)) q.add(m);
            }
        }
        return seen;
    }

    /**
     * CITY-29: the wall between the two levels: each upper column beside a lower one is masonry from the lower quay up (mossy at
     * its foot) with a railing on top (not at a stair's head); the stairs' sides solid masonry up to their step, a railing over it.
     */
    private void quayWall(Map<Long, int[]> quay, Set<Long> upper, Set<Long> stairTop, Map<Long, Integer> stairSide) {
        for (long c : upper) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = quay.get(c)[1];
            boolean wall = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                int[] lm = quay.get(m);
                if ((lm != null && !upper.contains(m) && lm[1] <= lev - 2) || stairSide.containsKey(m)) wall = true;
            }
            plan.upperQuay.add(c);
            if (!wall) continue;
            plan.quayWall.add(c);
            for (int y = sea + 2; y < lev; y++) plan.set(x, y, z, y <= sea + 3 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
            plan.set(x, lev, z, "minecraft:smooth_stone");
            if (!stairTop.contains(c)) plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
        }
        for (long c : quay.keySet()) if (!upper.contains(c)) plan.lowerQuay.add(c);
        for (Map.Entry<Long, Integer> e : stairSide.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = e.getValue(), ground = g(x, z);
            for (int y = Math.min(ground, sea + 1); y <= lev; y++) plan.set(x, y, z, y <= sea + 3 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
            plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
            for (int y = lev + 2; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
            plan.stairWalls.add(c);
            h.put(c, lev); fixed.put(c, lev); taken.add(c); reserved.add(c);
        }
    }

    /** The marina's main pontoon's length out from the quay, its fingers' length, every how many along. */
    static final int MARINA_OUT = 13, FINGER = 5, FINGER_EVERY = 4;

    /**
     * CITY-29 (user 11-05 "游艇码头"): a marina in the port's water the piers, ships and cranes left: from the lower quay at a shore
     * point a pontoon 2 wide straight out MARINA_OUT (a gangway a block over the water from the quay, then the pontoon at it),
     * fingers FINGER long either side every FINGER_EVERY, boats moored along them (sailing yachts and motor boats, 2 by 5). Its
     * whole box (open water 2 deep and more, clear of every work, the river's channel and the naval base) is checked first.
     */
    private void marina() {
        for (List<double[]> run : portRuns)
            for (double a = 8; a < run.get(run.size() - 1)[5] - 8; a += 3) {
                double[] pt = nearestArc(run, a);
                int x0 = (int) pt[0], z0 = (int) pt[1];
                long c0 = CityPlan.cell(x0, z0);
                Integer lev = plan.street.get(c0);
                if (lev == null || !plan.portQuay.contains(c0) || lev != sea + 2 || plan.upperQuay.contains(c0)) { marinaWhy.merge("not the lower quay", 1, Integer::sum); continue; }
                double[] sw = seaward(x0, z0);
                int[] v = axis(sw[0], sw[1]);
                int ux = -v[1], uz = v[0];
                if (!t.wet(x0 + v[0], z0 + v[1])) { marinaWhy.merge("no water ahead", 1, Integer::sum); continue; }
                int ws = t.water(x0 + v[0], z0 + v[1]);
                if (lev - 2 < ws || lev - 2 > ws + 1) { marinaWhy.merge("water level", 1, Integer::sum); continue; }   // the pontoon on the water or a block over it
                String why = null;
                for (int k = 1; k <= MARINA_OUT + 1 && why == null; k++)
                    for (int l = -FINGER - 2; l <= FINGER + 3 && why == null; l++) {
                        int x = x0 + v[0] * k + ux * l, z = z0 + v[1] * k + uz * l;
                        long c = CityPlan.cell(x, z);
                        if (!t.wet(x, z) || !portAll.contains(c)) why = "land";
                        else if (!reach(x, z)) why = "reach";
                        else if (taken.contains(c) || plan.street.containsKey(c) || navalSea.contains(c) || port.channel.contains(c) || plan.bridge.contains(c)) why = "taken";   // a crane's boom high over it is not in the way
                        else if (t.water(x, z) - t.ground(x, z) < 2) why = "shallow";
                    }
                if (why != null) { marinaWhy.merge(why, 1, Integer::sum); continue; }
                buildMarina(x0, z0, v[0], v[1], ux, uz, lev);
                return;
            }
    }

    private void buildMarina(int x0, int z0, int vx, int vz, int ux, int uz, int quayLev) {
        int ws = t.water(x0 + vx, z0 + vz), pl = quayLev - 2;   // the pontoon two under the quay, a step of one by the gangway
        String deck = "minecraft:spruce_slab[type=top,waterlogged=" + (pl == ws) + "]";
        // the main pontoon (lateral 0 and 1), its first row a gangway a block higher
        for (int k = 1; k <= MARINA_OUT; k++)
            for (int l = 0; l <= 1; l++) pontoon(x0 + vx * k + ux * l, z0 + vz * k + uz * l, k == 1 ? pl + 1 : pl, k == 1 ? "minecraft:spruce_planks" : deck);
        // fingers either side every FINGER_EVERY, a post at each tip; boats in the slips between them
        int boat = 0;
        for (int k = 4; k <= MARINA_OUT; k += FINGER_EVERY) {
            for (int sg = -1; sg <= 1; sg += 2) {
                for (int j = 1; j <= FINGER; j++) {
                    int l = sg < 0 ? -j : 1 + j;
                    pontoon(x0 + vx * k + ux * l, z0 + vz * k + uz * l, pl, deck);
                }
                int tl = sg < 0 ? -FINGER : 1 + FINGER;
                plan.set(x0 + vx * k + ux * tl, pl + 1, z0 + vz * k + uz * tl, "minecraft:spruce_fence");
                plan.fingers++;
                // a boat in the slip after this finger (rows k + 1, k + 2), alongside it
                if (k + 2 > MARINA_OUT) continue;
                int l0 = sg < 0 ? -FINGER : 2, bx = x0 + vx * (k + 1) + ux * l0, bz = z0 + vz * (k + 1) + uz * l0;
                Set<Long> hull = new HashSet<>();
                boolean free = true;
                for (int i = 0; i < FINGER; i++) for (int b = 0; b < 2; b++) {
                    int x = bx + ux * i + vx * b, z = bz + uz * i + vz * b;
                    if (taken.contains(CityPlan.cell(x, z)) || !t.wet(x, z) || t.water(x, z) - t.ground(x, z) < 2) free = false;
                    hull.add(CityPlan.cell(x, z));
                }
                if (!free) continue;
                // the bow away from the pontoon
                int bowSign = sg < 0 ? -1 : 1, ox = sg < 0 ? bx + ux * (FINGER - 1) : bx, oz = sg < 0 ? bz + uz * (FINGER - 1) : bz;
                CityPortWorks.boat(plan, ox, oz, ux * bowSign, uz * bowSign, vx, vz, ws, boat % 3 != 2);
                taken.addAll(hull);
                plan.harbour.addAll(hull);
                plan.boats.add(hull);
                boat++;
            }
        }
        plan.log.add("marina at " + x0 + "," + z0 + " out along " + vx + "," + vz + ": pontoon " + MARINA_OUT + ", fingers " + plan.fingers + ", boats " + plan.boats.size());
    }

    /** A pontoon column at level lev over the water (a slab floating on it, or the gangway's planks a block higher). */
    private void pontoon(int x, int z, int lev, String block) {
        long c = CityPlan.cell(x, z);
        plan.set(x, lev, z, block);
        for (int y = lev + 1; y <= lev + 4; y++) plan.set(x, y, z, CityPlan.AIR);
        putStreet(c, lev); plan.kinds.putValue(c, 3);
        plan.marina.add(c); plan.harbour.add(c);
        h.put(c, lev); fixed.put(c, lev); taken.add(c);
    }

    // ------------------------------------------------------------------ freight line (CITY-28)

    /** CITY-28: the freight junction's curve and the line's first straight beside the station, kept from the streets like its ground. */
    private final CityCellSet freightZone = new CityCellSet();
    /** The goods siding's length (five of the router's moves) and the router's search limit. */
    static final int SIDING = 24, FREIGHT_EXPAND = 300_000;
    /** Where the goods siding is looked for (in this order): 0 on the quay or a pier's deck, 1 on the port's paving (its streets
     *  too), 2 on the port's ground (paving or land within 35 of its water, half of it within 25). */
    private int sidingMode;
    static final String[] SIDING_ON = {"the quay", "the port's paving", "the port's ground"};
    /** The port's paving a goods siding lies on (the quay, the piers' decks, the port streets), for the freight line. */
    private final Set<Long> portPaved = new HashSet<>();
    private final Map<Long, Boolean> railBlockedAt = new HashMap<>();
    /** The freight line as laid (null: none); the cells over its track kept open for a train (written air or left alone). */
    private RailBuild freightLine;
    private final Set<Long> railOpen = new java.util.LinkedHashSet<>();
    /** Its buffer stop and goods station (packed position -> block), put back last like its track. */
    private final Map<Long, String> railKeep = new java.util.LinkedHashMap<>();

    /**
     * The junction on the station's track, 4 in from its outer end: {x, z, heading in (toward the buffer stop), turn (toward the
     * side away from the platform)}. A freight train off the line coming in turns there for the port.
     */
    private static int[] junction(CityStation st) {
        int hIn = heading(-st.ux, -st.uz), h1 = (hIn + 1) & 7;
        int turn = RailGeom.DX[h1] * st.vx + RailGeom.DZ[h1] * st.vz < 0 ? 1 : -1;
        return new int[]{st.x(CityStation.LENGTH - 4, 0), st.z(CityStation.LENGTH - 4, 0), hIn, turn};
    }

    static int heading(int dx, int dz) {
        for (int k = 0; k < 8; k++) if (RailGeom.DX[k] == Integer.signum(dx) && RailGeom.DZ[k] == Integer.signum(dz)) return k;
        throw new IllegalArgumentException("no heading " + dx + "," + dz);
    }

    /** CITY-28: a town on a great port's water keeps its freight junction's ground beside the station (sited with it). */
    private void freightSite() {
        if (port == null || p.mut(CityParams.MUT_NO_FREIGHT)) return;
        int[] j = junction(station);
        RailGeom.Bend b = RailGeom.bend(j[0], j[1], j[2], j[3]);
        for (double[] q : RailGeom.sample(b.s1x, 0, b.s1z, b.s2x, 0, b.s2z, b.a1x, b.a1z, b.a2x, b.a2z, 0.5)) keepFreight(q[0], q[2]);
        for (int i = 0; i <= 16; i++) keepFreight(b.bx + 0.5 + RailGeom.DX[b.hOut] * i, b.bz + 0.5 + RailGeom.DZ[b.hOut] * i);
    }

    private void keepFreight(double x, double z) {
        for (int i = -4; i <= 4; i++)
            for (int k = -4; k <= 4; k++) {
                int qx = (int) Math.floor(x) + i, qz = (int) Math.floor(z) + k;
                long c = CityPlan.cell(qx, qz);
                if (Math.hypot(qx + 0.5 - x, qz + 0.5 - z) <= 3.5 && !stationZone.contains(c)) freightZone.add(c);
            }
    }

    /** The station's local frame of a column: {a, b}. */
    private int[] local(CityStation st, int x, int z) {
        return new int[]{(x - st.ox) * st.ux + (z - st.oz) * st.uz, (x - st.ox) * st.vx + (z - st.oz) * st.vz};
    }

    /**
     * CITY-28 (user 11-05 "港口接铁路"): the great port's freight line, once the streets, the quay and its cranes stand (before the
     * houses). It leaves the station's track 4 in from the outer end (a junction: a 45 degree curve off the straight, on the side
     * away from the platform, so a train coming in off the line turns for the port) and runs as RAIL-1 lays a line - straights and
     * 45 degree bends, climbing at most 1 in 8 - over the town's free ground and across its streets on their paving (level
     * crossings), kept toward the town's edge, never over water, a lot, a plaza, a bridge or the station's and other works' ground,
     * nor under anything standing on a street (a crane's leg, a bollard). It ends on the quay: a straight goods siding 40 long,
     * level, all on the paving (most of it the quay), with a buffer stop at its end and Create's train station beside its middle
     * (the goods station, named for the town).
     */
    private void freight() {
        if (freightZone.isEmpty() || station == null) return;
        freightZone.clear();                                    // its ground the line's now, or the town's again
        if (plan.portQuay.isEmpty()) { plan.log.add("freight line: no great port"); return; }
        long t0 = System.nanoTime();
        int[] j = junction(station);
        RailGeom.Bend jb = RailGeom.bend(j[0], j[1], j[2], j[3]);
        int ty = station.trackY();
        // the junction's ground: dry, in the town, nothing of the town on it outside the station's ground
        Set<Long> jcells = new java.util.LinkedHashSet<>();
        for (double[] q : RailGeom.sample(jb.s1x, ty, jb.s1z, jb.s2x, ty, jb.s2z, jb.a1x, jb.a1z, jb.a2x, jb.a2z, 0.5))
            for (int i = -2; i <= 2; i++)
                for (int k = -2; k <= 2; k++) {
                    int qx = (int) Math.floor(q[0]) + i, qz = (int) Math.floor(q[2]) + k;
                    if (Math.hypot(qx + 0.5 - q[0], qz + 0.5 - q[2]) <= 1.6) jcells.add(CityPlan.cell(qx, qz));
                }
        for (long c : jcells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if ((t.wet(x, z) && !plan.ponds.contains(c)) || Math.hypot(x - cx, z - cz) > p.radius + 2 || (!stationZone.contains(c) && (plan.street.containsKey(c) || taken.contains(c) || lots.contains(c)))) {
                plan.log.add("freight line: the junction's ground is not free at " + x + "," + z);
                return;
            }
        }
        RailParams rp = new RailParams();
        rp.maxExpand = FREIGHT_EXPAND;
        rp.track = CityStation.TRACK_BLOCK;
        rp.flatCrossings = true;
        rp.overbridge = true;
        rp.townWorks = true;                                   // cuts to 8 (12 at the side), a viaduct over 6 of fill (10 at the side)
        rp.fillMax = 6;
        rp.cutMax = 8;
        RailTerrain rt = new RailTerrain() {
            @Override public int ground(int x, int z) { return g(x, z); }
            @Override public int water(int x, int z) { return openWater(x, z) ? t.water(x, z) : Integer.MIN_VALUE; }
            @Override public boolean wet(int x, int z) { return openWater(x, z); }
            @Override public boolean blocked(int x, int z) { return railBlocked(x, z); }
            @Override public int road(int x, int z) { Integer sl = plan.street.get(CityPlan.cell(x, z)); return sl == null ? Integer.MIN_VALUE : sl; }
            @Override public double cost(int x, int z) { return Math.max(0, p.radius * 0.75 - Math.hypot(x - cx, z - cz)) * 0.03; }   // toward the town's edge
        };
        // drawn toward the quay's middle
        double sx = 0, sz = 0;
        for (long c : plan.portQuay) { sx += CityPlan.cellX(c); sz += CityPlan.cellZ(c); }
        sx /= plan.portQuay.size(); sz /= plan.portQuay.size();
        long gc = plan.portQuay.iterator().next();
        for (long c : plan.portQuay) if (Math.hypot(CityPlan.cellX(c) - sx, CityPlan.cellZ(c) - sz) < Math.hypot(CityPlan.cellX(gc) - sx, CityPlan.cellZ(gc) - sz)) gc = c;
        // the port's paving a siding may lie on: the quay, the piers' decks, the port streets
        portPaved.clear();
        portPaved.addAll(plan.portQuay);
        portPaved.addAll(plan.portPiers);
        double reach = p.streetHalf + p.pavement + 0.5;
        for (CityPlan.Street st : plan.portStreets)
            for (int i = 0; i < st.n(); i++)
                for (int a = (int) Math.floor(st.x[i] - reach); a <= st.x[i] + reach; a++)
                    for (int b = (int) Math.floor(st.z[i] - reach); b <= st.z[i] + reach; b++)
                        if (Math.hypot(a - st.x[i], b - st.z[i]) <= reach && plan.street.containsKey(CityPlan.cell(a, b))) portPaved.add(CityPlan.cell(a, b));
        RailPlanner rpl = new RailPlanner(rt, rp, null);
        // the siding on the quay or a pier first, else on the port's paving (its streets too), else on its ground
        RailBuild probe = new RailBuild();
        List<List<int[]>> tail = new ArrayList<>();
        List<int[]> nodes = null;
        StringBuilder why = new StringBuilder();
        rp.greed = 1.5;
        for (int mode = 0; mode <= 5; mode++) {                  // 1 in 8 first, 1 in 4 on a hill
            sidingMode = mode % 3;
            rp.climb = mode < 3 ? 1 : 2;
            rp.maxExpand = sidingMode == 2 ? FREIGHT_EXPAND : FREIGHT_EXPAND / 5;   // the quay's and the paving's sidings are few: a short look
            probe = new RailBuild();
            nodes = rpl.routeLevelled(jb.bx, jb.bz, jb.hOut, ty, CityPlan.cellX(gc), CityPlan.cellZ(gc), (x, z, hd, y) -> {
                List<int[]> got = siding(x, z, hd, y);
                if (got == null) return false;
                tail.add(got);
                return true;
            }, probe);
            why.append(" ").append(SIDING_ON[sidingMode]).append(" (1 in ").append(8 / rp.climb).append("): ").append(probe.reached ? "found" : probe.expanded + " expanded");
            if (probe.reached) break;
        }
        if (!probe.reached) { plan.log.add("freight line: no way to a siding at the port (" + why.toString().trim() + ")"); return; }
        nodes.addAll(tail.get(tail.size() - 1));
        RailBuild fb = rpl.buildLevelled(nodes);
        // every level crossing on its street's paving (or a bridge over it)
        int off = 0;
        String first = "";
        for (double[] c : fb.line) {
            Integer sl = plan.street.get(CityPlan.cell((int) Math.floor(c[0]), (int) Math.floor(c[2])));
            if (sl != null && Math.abs(c[1] - (sl + 1)) > 1e-6 && Math.floor(c[1] + 1e-9) - 1 - sl < RailPlanner.OVER && off++ == 0) first = String.format(java.util.Locale.ROOT, " (first at %d,%d: track %.2f over paving %d)", (int) Math.floor(c[0]) - cx, (int) Math.floor(c[2]) - cz, c[1], sl);
        }
        if (off > 0) { plan.log.add("freight line: " + off + " points of it off a street's paving where it crosses" + first + "; nodes " + fb.nodes.size() + ", junction level " + ty); return; }
        layFreight(j, jb, ty, jcells, fb);
        plan.log.add(String.format(java.util.Locale.ROOT, "freight line: %.0f blocks from the junction at %d,%d to the siding at %d,%d along %d,%d, bends %d, S-curves %d, slopes %d, level crossings %d, bridges over a street %d, worst grade %.3f, siding on %s, %d expanded, %d ms",
                plan.railLength, j[0] - cx, j[1] - cz, plan.siding[0] - cx, plan.siding[1] - cz, RailGeom.DX[plan.siding[2]], RailGeom.DZ[plan.siding[2]], fb.bends + 1, fb.shifts, fb.ramps, fb.crossings, fb.overbridges, fb.worstGrade, SIDING_ON[sidingMode], probe.expanded, (System.nanoTime() - t0) / 1_000_000));
    }

    /**
     * The route nodes laying the goods siding on from route state (x, z, heading) - a bend to a compass heading first when it is
     * diagonal, then an S-curve across (up to 6, 12 to 23 along: its faces at least twice across apart, as Create asks) or a straight curve 9 to 15
     * along (to meet the siding between the router's 8 block steps) or neither, then up to two straights - or null when none fits.
     * Everything paved between the state and the siding's end lies at the siding's level (its curves are level).
     */
    private List<int[]> siding(int x, int z, int hd, int y) {
        Integer pd = portDist.get(CityPlan.cell(x, z));
        if (pd == null) return null;
        if (!RailGeom.diagonal(hd)) return sidingFrom(x, z, hd, y, null);
        for (int turn = -1; turn <= 1; turn += 2) {
            RailGeom.Bend b = RailGeom.bend(x, z, hd, turn);
            List<int[]> out = sidingFrom(b.bx, b.bz, b.hOut, y, b);
            if (out != null) { out.add(0, new int[]{b.bx, b.bz, b.hOut, 1, y}); return out; }
        }
        return null;
    }

    /** From compass state (x, z, hd), track level y (reached by {@code bend}, whose samples are checked here too): see {@link #siding}. */
    private List<int[]> sidingFrom(int x, int z, int hd, int y, RailGeom.Bend bend) {
        int dx = RailGeom.DX[hd], dz = RailGeom.DZ[hd], lev = y - 1;
        if (!levelWay(bend, lev)) return null;
        for (int o : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6})
            for (int len = o == 0 ? 0 : Math.max(12, 2 * Math.abs(o) + 1); len <= (o == 0 ? 15 : 23); len = len == 0 ? 9 : len + 1) {
                int ex = x + dx * len - dz * o, ez = z + dz * len + dx * o;
                RailGeom.Bend sh = len == 0 ? null : RailGeom.shift(x, z, hd, len, o);
                for (int m = 0; m <= 2; m++) {
                    if (!sidingOn(ex + dx * 8 * m, ez + dz * 8 * m, hd, lev)) continue;
                    if (!levelWay(sh, lev)) break;
                    boolean ok = true;
                    for (int i = 1; i <= 8 * m && ok; i++) if (!wayAt(ex + dx * i, ez + dz * i, lev)) ok = false;
                    if (!ok) continue;
                    List<int[]> out = new ArrayList<>();
                    if (sh != null) out.add(new int[]{ex, ez, hd, 2, y});
                    for (int k = 1; k <= m + SIDING / 8; k++) out.add(new int[]{ex + dx * 8 * k, ez + dz * 8 * k, hd, k > m ? 3 : 0, y});
                    return out;
                }
            }
        return null;
    }

    /** A level curve's samples (null: none) all where the track may lie at level lev + 1. */
    private boolean levelWay(RailGeom.Bend c, int lev) {
        if (c == null) return true;
        for (double[] q : RailGeom.sample(c.s1x, 0, c.s1z, c.s2x, 0, c.s2z, c.a1x, c.a1z, c.a2x, c.a2z, 0.5))
            if (!wayAt((int) Math.floor(q[0]), (int) Math.floor(q[2]), lev)) return false;
        return true;
    }

    /** The line may run level over column (x, z) with its track at lev + 1: not blocked, on paving at lev or land within 3 of it. */
    private boolean wayAt(int x, int z, int lev) {
        if (railBlocked(x, z)) return false;
        Integer sl = plan.street.get(CityPlan.cell(x, z));
        return sl != null ? sl == lev : Math.abs(g(x, z) - lev) <= 3;
    }

    private final Map<Long, Boolean> sidingAt = new HashMap<>();

    /**
     * Whether a goods siding fits from (x, z) on along compass heading hd with its track at lev + 1: SIDING + 1 columns where
     * {@link #sidingGround} lets it lie (half of them the quay, the port's paving or within 25 of its water, by {@link #sidingMode}),
     * nothing standing on them or beside them, no open water within 2 across; a place for the goods station two across from its
     * middle.
     */
    private boolean sidingOn(int x, int z, int hd, int lev) {
        long key = ((CityPlan.cell(x, z) * 8 + hd) * 4 + sidingMode) * 512 + (lev & 511);
        Boolean had = sidingAt.get(key);
        if (had != null) return had;
        boolean v = sidingOn0(x, z, hd, lev);
        sidingAt.put(key, v);
        return v;
    }

    private boolean sidingOn0(int x, int z, int hd, int lev) {
        int dx = RailGeom.DX[hd], dz = RailGeom.DZ[hd], near = 0;
        for (int i = 0; i <= SIDING; i++) {
            int qx = x + dx * i, qz = z + dz * i;
            long c = CityPlan.cell(qx, qz);
            if (railBlocked(qx, qz) || !sidingGround(qx, qz, lev)) return false;
            for (int l = -2; l <= 2; l++) if (openWater(qx - dz * l, qz + dx * l)) return false;
            Integer pd = portDist.get(c);
            if (sidingMode == 0 ? plan.portQuay.contains(c) || plan.portPiers.contains(c) : sidingMode == 1 ? portPaved.contains(c) : pd != null && pd <= 250) near++;
            if (sidingMode == 2 && pd == null) return false;
        }
        return near * 2 >= SIDING + 1 && goodsSide(x, z, hd, lev) != 0;
    }

    /** A column the siding (track at lev + 1) may lie on: paving at lev, or (on the port's ground) land within 2 of it. */
    private boolean sidingGround(int x, int z, int lev) {
        Integer sl = plan.street.get(CityPlan.cell(x, z));
        return sl != null ? sl == lev : sidingMode == 2 && Math.abs(g(x, z) - lev) <= 2;
    }

    /** The side (+1 / -1 across, 0 none) the goods station takes beside the siding's middle: at its level, nothing on it. */
    private int goodsSide(int x, int z, int hd, int lev) {
        int dx = RailGeom.DX[hd], dz = RailGeom.DZ[hd], mx = x + dx * SIDING / 2, mz = z + dz * SIDING / 2;
        for (int sg = 1; sg >= -1; sg -= 2) {
            int qx = mx - dz * 2 * sg, qz = mz + dx * 2 * sg;
            if (sidingGround(qx, qz, lev) && !railBlocked(qx, qz) && !openWater(qx, qz) && free27(qx, lev + 1, qz) && free27(qx, lev + 2, qz)) return sg;
        }
        return 0;
    }

    /** Water not built over (a pond filled, a pier's deck are not). */
    private boolean openWater(int x, int z) {
        long c = CityPlan.cell(x, z);
        return t.wet(x, z) && !plan.ponds.contains(c) && !plan.portPiers.contains(c);
    }

    /** Where a freight train may not run (its line's centre): see {@link #freight}; a street's furniture keeps a column clear round it. */
    private boolean railBlocked(int x, int z) {
        long c = CityPlan.cell(x, z);
        Boolean b = railBlockedAt.get(c);
        if (b == null) railBlockedAt.put(c, b = railBlocked0(x, z, c));
        return b;
    }

    private boolean railBlocked0(int x, int z, long c) {
        if (Math.hypot(x - cx, z - cz) > p.radius - 2 || (t.blocked(x, z) && !p.mut(CityParams.MUT_IGNORE_BLOCKED)) || openWater(x, z)) return true;
        if (stationZone.contains(c) || airportZone.contains(c) || fortZone.contains(c) || monumentZone.contains(c) || plan.naval.contains(c) || plan.bridge.contains(c) || spanDeck.contains(c) || (plan.harbour.contains(c) && !plan.portPiers.contains(c))) return true;
        if (plan.streetKind.getOrDefault(c, 0) == 2) return true;   // a plaza, the square
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) if (standing(x + i, z + k)) return true;
        return !plan.street.containsKey(c) && (taken.contains(c) || lots.contains(c));
    }

    /** Something of the town stands on column (x, z) in a train's way: a lot, or a street's furniture (a crane's leg, a bollard, a lamp). */
    private boolean standing(int x, int z) {
        long c = CityPlan.cell(x, z);
        if (lots.contains(c)) return true;
        Integer sl = plan.street.get(c);
        if (sl == null) return false;
        for (int y = sl + 1; y <= sl + 5; y++) {
            if (free27(x, y, z)) continue;
            String b = plan.get(x, y, z);
            if (y == sl + 1 && b.contains("_slab")) continue;   // a street's half step: its paving (the track takes its place)
            return true;
        }
        return false;
    }

    /** Writes the freight line: the junction and its curve, the line's earthworks and track, its curves, the buffer stop and the goods station. */
    private void layFreight(int[] j, RailGeom.Bend jb, int ty, Set<Long> jcells, RailBuild fb) {
        String stone = "minecraft:stone_bricks";
        // the junction's ground: the station's bank and wall cut back where the line leaves its track, ballast under the curve
        for (long c : jcells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            int[] ab = local(station, x, z);
            if (ab[0] >= 0 && ab[0] <= CityStation.LENGTH && ab[1] >= -1 && ab[1] <= 1) continue;   // the station's own track bed
            int gr = g(x, z);
            for (int y = gr + 1; y < ty - 1; y++) plan.set(x, y, z, stone);
            plan.set(x, ty - 1, z, "minecraft:gravel");
            for (int y = ty; y <= Math.max(gr, ty + 5); y++) plan.set(x, y, z, CityPlan.AIR);
            h.put(c, ty - 1); fixed.put(c, ty - 1); taken.add(c); plan.rail.add(c);
        }
        // the line's earthworks: not on a street (crossed on its paving, only cleared over it), the station's track bed, other works
        Map<Long, int[]> top = new HashMap<>();   // column -> {highest block written, lowest air written}
        // CITY-46 (v51): the quay wall's railing stays where the line's clearing only brushes it (the wider streets bring the line
        // along the upper quay's edge in the estuary): columns the line builds nothing on, only clears
        Set<Long> built = new HashSet<>();
        if (p.version >= 51) for (int[] op : fb.ops) if (op[3] != RailBuild.CLEAR) built.add(CityPlan.cell(op[0], op[2]));
        for (int[] op : fb.ops) {
            int x = op[0], y = op[1], z = op[2], kind = op[3];
            long c = CityPlan.cell(x, z);
            Integer sl = plan.street.get(c);
            if (sl != null && (kind == RailBuild.CLEAR ? y <= sl : y < sl + RailPlanner.OVER)) continue;   // its paving kept, a bridge's deck over it
            if (openWater(x, z) || (stationZone.contains(c) && local(station, x, z)[1] >= -2)) continue;
            if (lots.contains(c) || plan.naval.contains(c) || airportZone.contains(c) || fortZone.contains(c) || monumentZone.contains(c) || plan.harbour.contains(c) || plan.bridge.contains(c)) continue;
            if (sl == null && taken.contains(c) && !plan.rail.contains(c) && !stationZone.contains(c)) continue;
            if (kind == RailBuild.CLEAR && p.version >= 51 && plan.quayWall.contains(c) && !built.contains(c) && "minecraft:stone_brick_wall".equals(plan.get(x, y, z))) continue;
            plan.set(x, y, z, kind == RailBuild.CLEAR ? CityPlan.AIR : RailBuild.OFFLINE[kind]);
            if (sl != null) continue;
            int[] tp = top.computeIfAbsent(c, k -> new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE});
            if (kind == RailBuild.CLEAR) tp[1] = Math.min(tp[1], y); else if (kind != RailBuild.FENCE && kind != RailBuild.MAST) tp[0] = Math.max(tp[0], y);   // a fence or a mast stands on the ground
        }
        for (Map.Entry<Long, int[]> e : top.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lv = e.getValue()[0] != Integer.MIN_VALUE ? e.getValue()[0] : Math.min(g(x, z), e.getValue()[1] == Integer.MAX_VALUE ? g(x, z) : e.getValue()[1] - 1);
            h.put(c, lv); fixed.put(c, lv); taken.add(c); plan.railWorks.add(c);
        }
        // the line's own columns (its formation 5 wide), kept from the houses
        for (double[] c : fb.line)
            for (int i = -3; i <= 3; i++)
                for (int k = -3; k <= 3; k++) {
                    int x = (int) Math.floor(c[0]) + i, z = (int) Math.floor(c[2]) + k;
                    if (Math.hypot(x + 0.5 - c[0], z + 0.5 - c[2]) <= 2.6) { plan.rail.add(CityPlan.cell(x, z)); taken.add(CityPlan.cell(x, z)); }
                }
        // the track: the junction's two ends and its curve first, then the line's
        String tb = CityStation.TRACK_BLOCK;
        plan.set(j[0], ty, j[1], RailBuild.trackState(tb, j[2], true));
        plan.set(jb.bx, ty, jb.bz, RailBuild.trackState(tb, jb.hOut, true));
        plan.railTrack.add(new int[]{j[0], ty, j[1], j[2], 1});
        plan.railTrack.add(new int[]{jb.bx, ty, jb.bz, jb.hOut, 1});
        plan.railCurves.add(new double[]{j[0], ty, j[1], jb.bx, ty, jb.bz, jb.s1x, ty, jb.s1z, jb.s2x, ty, jb.s2z, jb.a1x, jb.a1z, jb.a2x, jb.a2z, 0});
        for (int[] b : fb.track) {
            if (b[0] == jb.bx && b[2] == jb.bz && b[1] == ty) continue;   // the junction's far end, laid already
            plan.set(b[0], b[1], b[2], RailBuild.trackState(tb, b[3], b[4] == 1));
            plan.railTrack.add(b);
        }
        plan.railCurves.addAll(fb.curves);
        // the siding's end: a buffer stop over its last block facing the trains that come in, the goods station beside its middle
        int[] end = fb.nodes.get(fb.nodes.size() - 1);
        int hd = end[2], ey = end[3], dx = RailGeom.DX[hd], dz = RailGeom.DZ[hd];
        int x0 = end[0] - dx * SIDING, z0 = end[1] - dz * SIDING, sg = goodsSide(x0, z0, hd, ey - 1);
        int dir = dx + dz < 0 ? 1 : 0;
        String buffer = CityStation.BUFFER_BLOCK + "[facing=" + CityStation.facing(-dx, -dz) + ",style=standard,waterlogged=false]";
        plan.set(end[0], ey + 1, end[1], buffer);
        railKeep.put(CityPlan.pack(end[0], ey + 1, end[1]), buffer);
        plan.railBinds.add(new int[]{end[0], ey + 1, end[1], 0, -1, 0, dir, 1});
        if (sg != 0) {
            int mx = x0 + dx * SIDING / 2, mz = z0 + dz * SIDING / 2, gx = mx - dz * 2 * sg, gz = mz + dx * 2 * sg;
            plan.set(gx, ey, gz, CityStation.STATION_BLOCK + "[assembling=false,waterlogged=false]");
            railKeep.put(CityPlan.pack(gx, ey, gz), CityStation.STATION_BLOCK + "[assembling=false,waterlogged=false]");
            plan.railBinds.add(new int[]{gx, ey, gz, mx - gx, 0, mz - gz, dir, 0});
            taken.add(CityPlan.cell(gx, gz));
        }
        plan.freightName = (plan.name.isEmpty() ? "" : plan.name + " ") + "港站";
        plan.siding = new int[]{x0, z0, hd, SIDING, ey};
        plan.railCrossings = fb.crossings;
        plan.railOverbridges = fb.overbridges;
        double jl = 0;
        double[][] js = RailGeom.sample(jb.s1x, 0, jb.s1z, jb.s2x, 0, jb.s2z, jb.a1x, jb.a1z, jb.a2x, jb.a2z, 0.5);
        for (int i = 1; i < js.length; i++) jl += Math.hypot(js[i][0] - js[i - 1][0], js[i][2] - js[i - 1][2]);
        plan.railLength = fb.length + jl;
        freightLine = fb;
        // the way kept open over the track (3 across, 4 up, round a curve too): cleared now (a batter of a higher part of the line
        // may have reached over a lower one) and kept so (freightTouchUp)
        List<double[]> pts = new ArrayList<>(fb.line);
        for (double[] q : js) pts.add(new double[]{q[0], ty, q[2], 0});
        for (double[] c : pts) {
            int y = (int) Math.floor(c[1] + 1e-6);
            for (int i = -2; i <= 2; i++)
                for (int k = -2; k <= 2; k++) {
                    int x = (int) Math.floor(c[0]) + i, z = (int) Math.floor(c[2]) + k;
                    if (Math.hypot(x + 0.5 - c[0], z + 0.5 - c[2]) > 2.1) continue;
                    for (int yy = y + 1; yy <= y + 4; yy++) railOpen.add(CityPlan.pack(x, yy, z));
                }
        }
        freightTouchUp();
    }

    /**
     * CITY-28: the passes after the line (lamps, step slabs at a crossing, a tram's rails, a roof's eaves) may have put something in
     * a train's way or on the track: the way taken out again, the track, its buffer stop and its goods station put back. Returns
     * the blocks put right.
     */
    private int freightTouchUp() {
        int n = 0;
        for (long k : railOpen) {
            int x = CityPlan.unpackX(k), y = CityPlan.unpackY(k), z = CityPlan.unpackZ(k);
            String b = plan.get(x, y, z);
            if (b != null && !b.equals(CityPlan.AIR) && !b.startsWith(CityStation.TRACK_BLOCK) && !b.startsWith(CityStation.BUFFER_BLOCK) && !b.startsWith(CityStation.STATION_BLOCK)) { plan.set(x, y, z, CityPlan.AIR); n++; }
        }
        String tb = CityStation.TRACK_BLOCK;
        for (int[] b : plan.railTrack) {
            String want = RailBuild.trackState(tb, b[3], b[4] == 1);
            if (!want.equals(plan.get(b[0], b[1], b[2]))) { plan.set(b[0], b[1], b[2], want); n++; }
        }
        for (Map.Entry<Long, String> e : railKeep.entrySet()) {
            int x = CityPlan.unpackX(e.getKey()), y = CityPlan.unpackY(e.getKey()), z = CityPlan.unpackZ(e.getKey());
            if (!e.getValue().equals(plan.get(x, y, z))) { plan.set(x, y, z, e.getValue()); n++; }
        }
        return n;
    }

    // ------------------------------------------------------------------ airport (CITY-21)
    private final CityCellSet airportZone = new CityCellSet();
    /** CITY-21 §11: the airport's ground and FORT_CLEAR round it (a fort leaves its banks room), filled on first use. */
    private Set<Long> airportNear;
    static final int FORT_CLEAR = 16;

    private boolean nearAirport(int x, int z) {
        if (airportZone.isEmpty()) return false;
        if (airportNear == null) {
            airportNear = new HashSet<>(airportZone);
            ArrayDeque<long[]> q = new ArrayDeque<>();
            for (long c : airportZone) q.add(new long[]{c, 0});
            while (!q.isEmpty()) {
                long[] o = q.poll();
                if (o[1] >= FORT_CLEAR) continue;
                int cx0 = CityPlan.cellX(o[0]), cz0 = CityPlan.cellZ(o[0]);
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    long n = CityPlan.cell(cx0 + d[0], cz0 + d[1]);
                    if (airportNear.add(n)) q.add(new long[]{n, o[1] + 1});
                }
            }
        }
        return airportNear.contains(CityPlan.cell(x, z));
    }
    private CityAirport airport;
    public static final int AIR_CUT = 12, AIR_FILL = 8;
    /**
     * CITY-21 §10 (user 11-04 "条件太苛刻了 ... 主动修改地形成复合要求的样子并适应地形"): where no place fits by AIR_CUT / AIR_FILL the
     * field is levelled harder - cut up to AIR_CUT_MAX, filled up to AIR_FILL_MAX (the build already fills from the natural ground up
     * and clears the air over it). Still dry ground only: no field over a river, a lake or the sea.
     */
    public static final int AIR_CUT_MAX = 22, AIR_FILL_MAX = 16;

    /**
     * CITY-21 (user 11-04 "还需要你做个机场 类似于二战的柏林首都机场", then "太小了 可能跑道就要300格 40宽"): the capital has an airport
     * after Berlin-Tempelhof in its outer ring, sited before the streets and the station. Its field lies along the rim, the runway on
     * a compass axis, parallel to the main street's line first (so the main street keeps clear of it), the band and the entrance
     * building inward toward the town. Every column of its ground: dry, free, inside the town, clear of the plaza, a fort and the
     * main street's line; its level the median ground, nothing to cut over AIR_CUT or fill over AIR_FILL. Least earthwork wins.
     */
    private void airportSite(double entry) {
        if (p.mut(CityParams.MUT_NO_AIRPORT) || !p.capital) return;
        airport = airportSite(t, p, cx, cz, entry, fortZone::contains, 1, false, Integer.MAX_VALUE, AIR_CUT, AIR_FILL);
        if (airport == null) {
            airport = airportSite(t, p, cx, cz, entry, fortZone::contains, 1, false, Integer.MAX_VALUE, AIR_CUT_MAX, AIR_FILL_MAX);   // CITY-21 §10
            if (airport != null) plan.log.add("airport on ground levelled harder (cut up to " + AIR_CUT_MAX + ", fill up to " + AIR_FILL_MAX + ")");
        }
        if (airport == null) {                                   // CITY-21 §11: no ground will do as it is: make it
            AirSite made = airportPlace(t, p, cx, cz, entry, fortZone::contains, 1, false, Integer.MAX_VALUE, TERRA, TERRA, true);
            if (made != null) {
                airport = made.airport;
                plan.log.add("airport on ground made for it (level " + (airport.floor - 1) + ", " + made.wet + " columns of water filled, earthwork about " + (long) made.work + " blocks)");
            }
        }
        if (airport == null) { plan.log.add("no site for the airport"); return; }
        airportZone.addAll(airport.zone());
    }

    /**
     * CITY-21 §11: the airport's banks, once the main street and the square are laid (they keep clear of them) and before the side
     * streets and lots (which keep clear of the banks).
     */
    private void airportBanks() {
        if (airport == null || p.mut(CityParams.MUT_NO_BANKS)) return;
        airportBanks = banks(airport);
        airportZone.addAll(airportBanks.banks.keySet());
        taken.addAll(airportZone);                               // nothing of the town's on it (quays, aprons, piers check this, not the zone)
        plan.log.add("airport banks " + airportBanks.banks.size() + " cells: filled " + airportBanks.filled + ", cut " + airportBanks.cut
                + ", dams " + airportBanks.dams + ", lips " + airportBanks.lips + ", steps " + airportBanks.steps);
    }

    private CityEarthworks airportBanks;

    /**
     * CITY-21 §11: the banks round the airport's field (CityEarthworks), kept two off the streets laid so far (the main street and the
     * square), off the plaza, a fort, the station, the avenue's way into the town and the snapshot's edge.
     */
    private CityEarthworks banks(CityAirport ap) {
        Map<Long, Integer> top = new HashMap<>();
        for (int a = -ap.extension; a <= CityAirport.LEN + ap.extension; a++)
            for (int b = 0; b <= CityAirport.COURT_B1; b++)
                if (ap.covers(a, b)) top.put(CityPlan.cell(ap.x(a, b), ap.z(a, b)), ap.floor - 1);
        int edge = p.radius + 27;
        java.util.function.LongPredicate keep = k -> {
            int x = CityPlan.cellX(k), z = CityPlan.cellZ(k);
            if (Math.abs(x - cx) > edge || Math.abs(z - cz) > edge) return true;                          // the snapshot's edge
            if ((sqR > 0 ? Math.hypot(x - sqX, z - sqZ) : Math.hypot(x - cx, z - cz)) < plazaReach() + 14 || fortZone.contains(k) || stationZone.contains(k)) return true;   // CITY-24: the round square's room
            for (int dx = -2; dx <= 2; dx++)                                                               // the main street and the square, two out
                for (int dz = -2; dz <= 2; dz++)
                    if (plan.street.containsKey(CityPlan.cell(x + dx, z + dz))) return true;
            // the avenue's way from where it starts (three out from the forecourt) to the square (it may have to go all the way)
            int b = (x - ap.ox) * ap.vx + (z - ap.oz) * ap.vz;
            if (b <= CityAirport.COURT_B1 + 2) return false;
            double fx = ap.x((int) CityAirport.AC, CityAirport.COURT_B1 + 3), fz = ap.z((int) CityAirport.AC, CityAirport.COURT_B1 + 3);
            double vx = cx - fx, vz = cz - fz, l2 = vx * vx + vz * vz, u = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((x - fx) * vx + (z - fz) * vz) / l2));
            return Math.hypot(fx + u * vx - x, fz + u * vz - z) <= CityAirport.AVENUE + 1;
        };
        return CityEarthworks.around(t, top, keep, CityEarthworks.REACH);
    }

    /** CITY-21 §11: "no bound" for the earthwork of an airport on ground made for it. */
    static final int TERRA = 100_000;

    /** CITY-21 §11: an airport's place with its earthwork (blocks, estimated from the cells looked at) and the water columns it fills. */
    public static final class AirSite {
        public final CityAirport airport;
        public final double work;
        public final int wet;

        AirSite(CityAirport airport, double work, int wet) {
            this.airport = airport; this.work = work; this.wet = wet;
        }
    }

    public static CityAirport airportSite(CityTerrain t, CityParams p, int cx, int cz, double entry, java.util.function.LongPredicate taken, int stride, boolean first, int budget, int cut, int fill) {
        AirSite s = airportPlace(t, p, cx, cz, entry, taken, stride, first, budget, cut, fill, false);
        return s == null ? null : s.airport;
    }

    /**
     * CITY-21: the airport's site for a capital at cx, cz, by the rules above: every compass axis and side, the band's distance in from
     * the rim, a shift along it; each fitting place scored by its earthwork, the runway along the main street's line first. Every
     * stride-th cell of the airport's ground is looked at (1 for the plan; the test command's search reads the generator's heights,
     * which are dear, so it samples). {@code first}: the first place that fits rather than the best; at most {@code budget} cells are
     * read in all; {@code cut}, {@code fill}: the most earth taken off or put on a column. Null when none fits (or the budget ran out).
     * {@code wetOk} (CITY-21 §11, ground made for the airport): water in the field too, filled from its bed; the level then at least one
     * over the highest water in it, a column of water filled counting half again its height.
     */
    public static AirSite airportPlace(CityTerrain t, CityParams p, int cx, int cz, double entry, java.util.function.LongPredicate taken, int stride, boolean first, int budget, int cut, int fill, boolean wetOk) {
        double ex = Math.cos(entry), ez = Math.sin(entry);
        double best = Double.MAX_VALUE;
        AirSite pick = null;
        int extension = p.version >= 52 && p.capital && p.radius >= CityParams.CAPITAL_RADIUS ? CityAirport.EXTENSION : 0;
        int[] ab = CityAirport.zoneAB(extension);
        int[] lv = new int[ab.length / 2 / stride + 1];
        boolean[] wv = new boolean[lv.length];
        double half = CityAirport.LEN / 2.0 + extension + 2;
        int read = 0;
        int cMax = (int) Math.floor(Math.sqrt((double) p.radius * p.radius - half * half)) - 3;
        for (int[] u : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            double align = Math.abs(u[0] * ex + u[1] * ez);          // the runway along the main street's line first (it keeps clear of it)
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                int nx = -u[1] * sgn, nz = u[0] * sgn;                // outward, toward the rim
                for (int c = cMax; c >= cMax - 12; c -= 4)
                    for (int shift = -8; shift <= 8; shift += 4) {
                        int ox = cx + nx * c - u[0] * (CityAirport.LEN / 2 - shift), oz = cz + nz * c - u[1] * (CityAirport.LEN / 2 - shift);
                        CityAirport ap = new CityAirport(ox, oz, u[0], u[1], -nx, -nz, 0, extension);
                        int n = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, waterTop = Integer.MIN_VALUE, wet = 0;
                        boolean ok = true;
                        for (int i = 0; i < ab.length; i += 2 * stride) {
                            if (++read > budget) return first ? null : pick;
                            int x = ap.x(ab[i], ab[i + 1]), z = ap.z(ab[i], ab[i + 1]);
                            long k = CityPlan.cell(x, z);
                            double d = Math.hypot(x - cx, z - cz), off = Math.abs((x - cx) * ez - (z - cz) * ex);
                            boolean w = t.wet(x, z);
                            // The entry road ends at the plaza. Its imaginary continuation behind the plaza
                            // must not rule out the opposite side of a diagonal approach.
                            boolean entryRoad = off < 12 && (extension == 0 || (x-cx)*ex + (z-cz)*ez >= 0);
                            if (d > p.radius || d < p.plaza + 14 || entryRoad || w && (!wetOk || p.version >= 55) || t.blocked(x, z) || taken.test(k)) { ok = false; break; }
                            int g = t.ground(x, z);
                            if (w) { waterTop = Math.max(waterTop, t.water(x, z)); wet++; }
                            lo = Math.min(lo, g); hi = Math.max(hi, g);
                            if (hi - lo > cut + fill) { ok = false; break; }   // no level cuts and fills within bounds (it fails below too)
                            wv[n] = w;
                            lv[n++] = g;
                        }
                        if (!ok || n == 0) continue;
                        int[] sorted = java.util.Arrays.copyOf(lv, n);
                        java.util.Arrays.sort(sorted);
                        int f = sorted[sorted.length / 2] + 1;
                        if (waterTop != Integer.MIN_VALUE) f = Math.max(f, waterTop + 2);   // CITY-21 §11: the field over the water in it
                        double work = 0;
                        for (int q = 0; q < n; q++) {
                            int g = lv[q];
                            if (g - (f - 1) > cut || (f - 1) - g > fill) { ok = false; break; }
                            work += Math.abs(g - (f - 1)) * (wv[q] ? 1.5 : 1);
                        }
                        if (!ok) continue;
                        double score = work + (1 - align) * 40000 + Math.abs(shift) * 200;
                        if (!first && score >= best) continue;
                        // The coarse fallback can miss a narrow channel between samples. The real
                        // runway always uses stride one. Check its perimeter against raised water, too.
                        if (p.version >= 55 && (wetOk || stride == 1)) {
                            for (int i = 0; i < ab.length && ok; i += 2) {
                                int x = ap.x(ab[i], ab[i + 1]), z = ap.z(ab[i], ab[i + 1]);
                                if (stride > 1 && ++read > budget) return first ? null : pick;
                                if (stride > 1 && t.wet(x, z)) { ok = false; break; }
                                for (int[] d : CityAngled.STEP) {
                                    int nx1 = x + d[0], nz1 = z + d[1];
                                    if (t.channel(nx1, nz1) && t.water(nx1, nz1) >= f) { ok = false; break; }
                                }
                            }
                            if (!ok) continue;
                        }
                        if (first) return new AirSite(ap.at(f), work * stride, wet * stride);
                        if (score < best) { best = score; pick = new AirSite(ap.at(f), work * stride, wet * stride); }
                    }
            }
        }
        return pick;
    }

    /** CITY-21: the airport's avenue runs at most this far from the forecourt to a street. */
    static final int AVENUE_MAX = 60;

    /**
     * CITY-21: the airport built on its site (after the streets, before the houses). From its forecourt an avenue as wide as the
     * entrance's middle runs straight into the town (toward the main street and the plaza) to the first street; when its middle line
     * meets none, a paved path found round what stands in the way.
     */
    private void airport() {
        if (airport == null) return;
        CityAirport.Built b = airport.build(plan, (x, z) -> t.ground(x, z), p.mut(CityParams.MUT_BARE_AIRPORT));
        plan.airportMarks.addAll(b.marks);
        for (Map.Entry<Long, Integer> e : b.surface.entrySet()) { taken.add(e.getKey()); h.put(e.getKey(), e.getValue()); fixed.put(e.getKey(), e.getValue()); }
        if (airportBanks != null) {                              // CITY-21 §11: its banks
            airportBanks.write(plan);
            plan.airportBanks.putAll(airportBanks.banks);
            for (Map.Entry<Long, int[]> e : airportBanks.banks.entrySet()) { taken.add(e.getKey()); h.put(e.getKey(), e.getValue()[0] + 1); fixed.put(e.getKey(), e.getValue()[0] + 1); }
        }
        plan.runway.addAll(b.runway);
        java.util.function.LongPredicate free = m -> {
            int x = CityPlan.cellX(m), z = CityPlan.cellZ(m);
            return !airportZone.contains(m) && !stationZone.contains(m) && !fortZone.contains(m) && inside(x, z) && !t.wet(x, z) && !t.blocked(x, z) && !taken.contains(m) && !lots.contains(m);
        };
        int ac = (int) CityAirport.AC, b0 = CityAirport.COURT_B1 + 3, path = 0;
        String how = "avenue";
        long end = Long.MIN_VALUE;
        for (int k = 0; k <= AVENUE_MAX; k++) {
            long c = CityPlan.cell(airport.x(ac, b0 + k), airport.z(ac, b0 + k));
            if (plan.street.containsKey(c)) { end = c; path = k; break; }
            if (!free.test(c)) break;
        }
        if (end != Long.MIN_VALUE) {
            int street = plan.street.get(end);
            for (int a = ac - CityAirport.AVENUE; a <= ac + CityAirport.AVENUE; a++) {
                int lev = airport.floor - 1;
                for (int k = 0; k < path; k++) {
                    long c = CityPlan.cell(airport.x(a, b0 + k), airport.z(a, b0 + k));
                    if (plan.street.containsKey(c) || !free.test(c)) break;
                    int left = path - k;
                    int want = lev + Integer.signum(street - lev) * Math.max(0, Math.abs(street - lev) - (left - 1));
                    lev = Math.abs(want - lev) > 1 ? lev + Integer.signum(want - lev) : want;
                    pave(c, lev);
                }
            }
        } else {
            how = "path";
            Map<Long, Long> from = new HashMap<>();
            ArrayDeque<Long> q = new ArrayDeque<>();
            q.add(b.doorOut);
            from.put(b.doorOut, b.doorOut);
            while (!q.isEmpty() && end == Long.MIN_VALUE) {
                long c = q.poll();
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                for (int[] d : CityAngled.STEP) {
                    long m = CityPlan.cell(x + d[0], z + d[1]);
                    if (from.containsKey(m)) continue;
                    if (plan.street.containsKey(m)) { from.put(m, c); end = m; break; }
                    if (!free.test(m) || from.size() > 60000) continue;   // CITY-21 §11: out of a field banked all round, far on rough ground
                    from.put(m, c);
                    q.add(m);
                }
            }
            if (end != Long.MIN_VALUE) {
                List<Long> cells = new ArrayList<>();
                for (long c = from.get(end); c != b.doorOut; c = from.get(c)) cells.add(c);
                cells.add(b.doorOut);
                java.util.Collections.reverse(cells);                                        // forecourt side first
                int lev = airport.floor - 1, street = plan.street.get(end), n = cells.size();
                for (int k = 0; k < n; k++) {
                    int left = n - k;
                    int want = lev + Integer.signum(street - lev) * Math.max(0, Math.abs(street - lev) - (left - 1));
                    lev = Math.abs(want - lev) > 1 ? lev + Integer.signum(want - lev) : want;
                    pave(cells.get(k), lev);
                }
                path = n;
            }
        }
        plan.airport = airport;
        plan.log.add("airport at " + (airport.ox - cx) + "," + (airport.oz - cz) + " runway along " + airport.ux + "," + airport.uz + ", field level " + airport.floor
                + ", runway " + plan.runway.size() + " cells, " + how + " " + (end == Long.MIN_VALUE ? "none" : path) + " to a street");
    }

    /** Angle between two directions, 0 to pi. */
    private static double turn(double a, double b) {
        double d = Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI));
        return d;
    }

    /**
     * CITY-11 round 2: the fort ruin built on its site (after the streets, before the houses), and a footpath from its causeway the
     * shortest way over free ground to the nearest street.
     */
    private void fort() {
        if (fortZone.isEmpty()) return;
        CityFort.Built b = CityFort.build(plan, fortX, fortZ, fortNx, fortNz, this::g, seed);
        for (long c : b.star) taken.add(c);
        for (long c : b.ditch) taken.add(c);
        Map<Long, Long> from = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        q.add(b.gateOut);
        from.put(b.gateOut, b.gateOut);
        long end = Long.MIN_VALUE;
        while (!q.isEmpty() && end == Long.MIN_VALUE) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : CityAngled.STEP) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                if (from.containsKey(m)) continue;
                if (plan.street.containsKey(m)) { from.put(m, c); end = c; break; }
                if (!inside(x + d[0], z + d[1]) || t.wet(x + d[0], z + d[1]) || t.blocked(x + d[0], z + d[1]) || taken.contains(m) || lots.contains(m) || Math.hypot(x + d[0] - fortX, z + d[1] - fortZ) > p.radius) continue;
                from.put(m, c);
                q.add(m);
            }
        }
        List<Long> path = new ArrayList<>();
        for (long c = end; end != Long.MIN_VALUE; c = from.get(c)) { path.add(c); if (c == b.gateOut) break; }
        for (long c : path) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), gr = g(x, z);
            plan.set(x, gr, z, "minecraft:dirt_path");
            plan.set(x, gr + 1, z, CityPlan.AIR);
            plan.set(x, gr + 2, z, CityPlan.AIR);
            taken.add(c); h.put(c, gr); fixed.put(c, gr);
        }
        plan.fort.addAll(b.star);
        plan.fortLevel.putAll(b.level);
        plan.fortZone.addAll(fortZone);
        plan.fortX = fortX; plan.fortZ = fortZ; plan.fortFloor = fortGs; plan.fortPath = path.size();
        plan.log.add("fort ruin at " + (fortX - cx) + "," + (fortZ - cz) + " on ground " + fortGs + " (revetment whole " + b.whole + ", broken " + b.broken + "), path " + path.size() + " to a street");
    }

    /** CITY-11: the town's kind from its ground (sea, river, hills) and province, its name; logged. */
    private void identity(long seed) {
        java.util.List<Integer> gs = new ArrayList<>();
        for (int x = cx - p.radius; x <= cx + p.radius; x += 4)
            for (int z = cz - p.radius; z <= cz + p.radius; z += 4)
                if (Math.hypot(x - cx, z - cz) <= p.radius && !t.wet(x, z)) gs.add(t.ground(x, z));
        java.util.Collections.sort(gs);
        int relief = gs.isEmpty() ? 0 : gs.get(gs.size() * 9 / 10) - gs.get(gs.size() / 10);
        kind = p.version >= 54 ? CityIdentity.role(riverTown, seaTown, relief, province, seed)
                : CityIdentity.kind(riverTown, seaTown, relief, province);
        plan.kind = CityIdentity.TYPES[kind];
        terrainStyle(seed, relief);
        if (p.version >= 55 && !p.mut(CityParams.MUT_NO_IDENTITY) && !p.mut(CityParams.MUT_NO_TERRAIN_STYLE)) {
            plan.region = new CityRegion(p, t, cx, cz, province, relief, seaTown, riverTown, kind, seed);
            CityRegion.Culture style = plan.region.culture;
            swapTo(0, style.a);
            swapTo(1, style.b);
            wallTown = style.wall;
            roofTown = style.roof;
            favRoof = style.gable;
            roadStyle = style.street;
            treeMain = style.tree;
            squareStyle = plan.region.signature % SQUARES.length;
            p.branchEvery = plan.region.gap;
            plan.character = plan.region.description() + " | " + style.facade + "/" + style.tiles;
            plan.log.add(plan.character);
        }
        plan.seaPort = seaTown;
        // a town on the sea takes a harbour's name half the time (-haven, -sluis, -zijl, -duin, -hoek)
        plan.name = CityIdentity.name(seed ^ (0x51ED27L * (province + 1)), cx, cz, seaTown && CityFort.hash(seed, cx, 77, cz) < 0.5 ? CityIdentity.PORT : kind);   // the province too: two provinces' towns of one seed and site differ
        plan.log.add("town " + plan.name + ": " + plan.kind + (seaTown ? " with a sea port" : "") + " in " + plan.province + " (ground spread " + relief + ")");
    }

    /**
     * CITY-30 (user 11-05 "按地形换城的风格"): the town's style by its ground (CityIdentity.style) over its province's, each of its
     * colours, gable, road and street trees the style's STYLE_ODDS of the time (by the seed, not the designs' draw). A plain town
     * keeps its province's.
     */
    private void terrainStyle(long seed, int relief) {
        int st = CityIdentity.style(riverTown, seaTown, relief);
        plan.style = CityIdentity.STYLES[st];
        if (st == CityIdentity.PLAIN || p.mut(CityParams.MUT_NO_TERRAIN_STYLE)) return;
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + 0x7E55A1L);
        double o = CityIdentity.STYLE_ODDS;
        if (r.nextDouble() < o) { swapTo(0, CityIdentity.STYLE_PALETTES[st][0]); swapTo(1, CityIdentity.STYLE_PALETTES[st][1]); }
        if (r.nextDouble() < o) wallTown = CityIdentity.STYLE_WALL[st];
        if (r.nextDouble() < o) roofTown = CityIdentity.STYLE_ROOF[st];
        if (r.nextDouble() < o) quartzTown = CityIdentity.STYLE_QUARTZ[st];
        if (r.nextDouble() < o) roadStyle = CityIdentity.STYLE_ROAD[st];
        if (r.nextDouble() < o) favRoof = CityIdentity.STYLE_GABLE[st];
        if (r.nextDouble() < o) { treeMain = CityIdentity.STYLE_TREE[st][0]; treeSecond = CityIdentity.STYLE_TREE[st][1]; }
        if (wallTown == 1 && roofTown == 2) roofTown = 0;
        plan.character = CityAngled.PALETTES[palOrder[0]][0] + "/" + CityAngled.PALETTES[palOrder[1]][0] + " " + CityAngled.ROOFS[favRoof]
                + " | walls " + WALLS[wallTown] + ", roofs " + ROOFS_T[roofTown] + ", trim " + (quartzTown ? "quartz" : "sandstone") + ", road " + ROADS[roadStyle] + ", square " + SQUARES[squareStyle];
        plan.skyline = plan.skyline.replaceAll(", trees .*$", ", trees " + CityIdentity.TREES[treeMain] + "/" + CityIdentity.TREES[treeSecond]);
        plan.log.add("style " + plan.style + ": " + plan.character);
    }

    private double wd(double x, double z) {
        int i = (int) Math.round(x) - cx + wdr, j = (int) Math.round(z) - cz + wdr;
        if (wdist == null || i < 0 || j < 0 || i >= wdn || j >= wdn) return 1e6;
        return wdist[i * wdn + j];
    }

    /** Unit direction away from the water at (x, z); null where it is undefined (on the water, a ridge between two waters). */
    private double[] wgrad(double x, double z) {
        double gx = wd(x + 2, z) - wd(x - 2, z), gz = wd(x, z + 2) - wd(x, z - 2), l = Math.hypot(gx, gz);
        if (l < 0.5 || l > 100) return null;
        return new double[]{gx / l, gz / l};
    }

    /** The straight line from (x, z) to (gx, gz) crosses open water. */
    private boolean across(double x, double z, double gx, double gz) {
        double l = Math.hypot(gx - x, gz - z);
        for (double s = 2; s < l; s += 2) if (wd(x + (gx - x) * s / l, z + (gz - z) * s / l) < 0.5) return true;
        return false;
    }

    /**
     * A street along the shore at distance {@code dist} from the water: steps of 3, the heading of the least cost (off the line
     * now and two steps on, turning, climbing); stops at the town's edge, water it cannot pass, another street, or after turning
     * round half a circle (the end of a river arm).
     */
    static double CLIMB = 2;

    private List<double[]> contour(double x, double z, double ang, double dist, int steps, LongPredicate avoid) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{x, z});
        double turned = 0;
        for (int k = 0; k < steps; k++) {
            if (p.version >= 41 && !inside(x + Math.cos(ang) * 3, z + Math.sin(ang) * 3)) break;   // CITY-35: ends at the edge, not along it
            double best = Double.MAX_VALUE, ba = 0, bx = 0, bz = 0;
            for (double d : new double[]{0, -0.12, 0.12, -0.25, 0.25, -0.4, 0.4, -0.6, 0.6}) {
                double a = ang + d, nx = x + Math.cos(a) * 3, nz = z + Math.sin(a) * 3;
                if (!inside(nx, nz) || !clear(nx, nz)) continue;
                double climb = Math.abs(g((int) Math.round(nx), (int) Math.round(nz)) - g((int) Math.round(x), (int) Math.round(z))) / 3.0;
                // off the line, turning, and climbing: a row on a hillside keeps near its level (houses either side within their
                // foundations) rather than exactly to the distance
                double cost = Math.abs(wd(nx, nz) - dist) * 0.4 + Math.abs(wd(nx + Math.cos(a) * 3, nz + Math.sin(a) * 3) - dist) * 0.3 + Math.abs(d) * 2 + climb * CLIMB;
                if (cost < best) { best = cost; ba = a; bx = nx; bz = nz; }
            }
            if (best == Double.MAX_VALUE) break;
            turned += ba - ang;
            if (Math.abs(turned) > Math.PI) break;
            ang = ba; x = bx; z = bz;
            pts.add(new double[]{x, z});
            if (avoid != null && k > 2 && avoid.test(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;
        }
        return pts;
    }

    /** Where a street crosses the quay line ({x, z, level} of its sample on the land side), bridges aside. */
    private List<double[]> crossings(CityPlan.Street st, double dist) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < st.n(); i++) {
            double a = wd(st.x[i], st.z[i]) - dist, b = wd(st.x[i + 1], st.z[i + 1]) - dist;
            if ((a >= 0) == (b >= 0)) continue;
            int k = a >= 0 ? i : i + 1;
            out.add(new double[]{st.x[k], st.z[k], st.level[k]});
        }
        return out;
    }

    /** Cells laid by the river rows (quays and the streets parallel to the river): lanes cross them, rows stop at them. */
    private final Set<Long> rowCells = new HashSet<>();

    /**
     * The river town's streets, a grid bent to the river: rows along the water at the quay line (distance w + 5) and every 44
     * further inland (lines of equal distance from the water: on a valley side nearly level), lanes square to them every 44 or so
     * running inland along the slope of the distance (flow lines: square to every row), bridges from the quays. Rows start where a
     * street already laid (the main street, a lane, a bridge) crosses their line, at its level; every street's levels meet the
     * streets it crosses (anchored profile). Repeated until nothing new is laid.
     */
    private void riverStreets(CityPlan.Street main, int centre, int hw, List<CityPlan.Street> quays, List<CityPlan.Street> sides, List<CityPlan.Street> cross) {
        // rows 52 apart (two turned houses back to back, 13 deep, with their yards: blocks of 44 left wedges too small for a house
        // where rows, lanes and the main street meet at a slant), lanes 56 apart
        int w = hw + p.pavement, gap = p.branchEvery + 12;
        double d0 = w + 5;                                 // four rows of quay between the pavement and the water
        int rowsOut = (int) Math.ceil(2.0 * p.radius / gap);
        List<CityPlan.Street> sources = new ArrayList<>(), rows = new ArrayList<>();
        sources.add(main);
        if (crossings(main, d0).isEmpty()) {               // the main street keeps off the river: a lane down to it
            CityPlan.Street c = connector(main, hw, d0);
            if (c != null) { sides.add(c); sources.add(c); }
        }
        Set<CityPlan.Street> laned = new HashSet<>(), seeded = new HashSet<>();
        boolean bridged = false;
        for (int pass = 0; pass < 5; pass++) {
            int before = plan.streets.size();
            for (CityPlan.Street src : new ArrayList<>(sources)) {
                if (!seeded.add(src)) continue;
                for (int k = 0; k <= rowsOut; k++)
                    for (double[] c : crossings(src, d0 + k * gap)) {
                        if (nearRow(c[0], c[1], 2 * w + 8)) continue;
                        for (CityPlan.Street r : row(c, d0 + k * gap, hw)) { rows.add(r); if (k == 0) quays.add(r); else cross.add(r); }
                    }
            }
            if (!bridged && !quays.isEmpty()) {            // bridges once the near quays stand; their far ends seed the far bank's rows
                bridged = true;
                for (CityPlan.Street q : new ArrayList<>(quays)) for (CityPlan.Street b : bridgesFrom(q, hw)) { sides.add(b); sources.add(b); }
            }
            for (CityPlan.Street r : new ArrayList<>(rows)) {
                if (!laned.add(r)) continue;
                for (CityPlan.Street ln : lanes(r, hw, gap + 4)) { sides.add(ln); sources.add(ln); }
            }
            if (plan.streets.size() == before) break;
        }
        if (rows.isEmpty()) {                              // no row would lie: the main street's side streets instead
            comb(main, centre, hw, sides, cross, null);
            plan.log.add("river town: no rows along the river, side streets " + sides.size());
            return;
        }
        plan.log.add("river town: quays " + quays.size() + ", rows inland " + cross.size() + ", lanes " + sides.size() + ", bridges " + spans.size());
    }

    private boolean nearRow(double x, double z, int r) {
        int ix = (int) Math.round(x), iz = (int) Math.round(z);
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (dx * dx + dz * dz <= r * r && rowCells.contains(CityPlan.cell(ix + dx, iz + dz))) return true;
        return false;
    }

    /** A row from a crossing {x, z, level}: both ways along the line of equal distance, anchored, laid; stops at another row. */
    private List<CityPlan.Street> row(double[] seed, double dist, int hw) {
        List<CityPlan.Street> out = new ArrayList<>();
        int w = hw + p.pavement;
        double[] gr = wgrad(seed[0], seed[1]);
        if (gr == null) return out;
        int ix = (int) Math.round(seed[0]), iz = (int) Math.round(seed[1]), rr = 2 * w + 4;
        for (int dir = -1; dir <= 1; dir += 2) {
            LongPredicate avoid = c -> {
                long dx = CityPlan.cellX(c) - ix, dz = CityPlan.cellZ(c) - iz;
                return (dx * dx + dz * dz > (long) rr * rr) && rowCells.contains(c);
            };
            List<double[]> raw = contour(seed[0], seed[1], Math.atan2(gr[0] * dir, -gr[1] * dir), dist, 2 * p.radius / 3 + 10, avoid);
            CityPlan.Street st = raw.size() < 6 ? null : buildable(anchored(1, raw, (int) seed[2], hw), dist < hw + p.pavement + 6 ? 30 : 14);
            if (st == null || !lay(st, hw)) { plan.log.add("row at " + (int) dist + " from " + (ix - cx) + "," + (iz - cz) + " not laid (" + raw.size() + " steps" + (st == null ? ", no profile" : "") + ")"); continue; }
            out.add(plan.streets.get(plan.streets.size() - 1));
            rowCells.addAll(lastLaid);
        }
        return out;
    }

    /**
     * Lanes from a row, inland, every {@code gap} or so where no lane or other street leaves already: square to the row, then
     * steered gently along the slope of the distance from the water, on to the next row out (meeting its level; where it has none
     * yet, the lane's end starts it) - not across every row: lanes run through to the edge made a mesh of crossings where two
     * river arms meet.
     */
    private List<CityPlan.Street> lanes(CityPlan.Street r, int hw, int gap) {
        List<CityPlan.Street> out = new ArrayList<>();
        int w = hw + p.pavement;
        for (int i = gap / 3 + rng.nextInt(8); i < r.n() - 8; i += 6) {
            double nx = -r.dz[i], nz = r.dx[i];
            double[] gi = wgrad(r.x[i], r.z[i]);
            if (gi == null) continue;
            int s = nx * gi[0] + nz * gi[1] >= 0 ? 1 : -1;     // inland
            // no lane, main street or bridge within half a block's width of where this one would leave
            double qx = r.x[i] + nx * s * (w + 6), qz = r.z[i] + nz * s * (w + 6);
            boolean near = false;
            int rad = gap / 2 - 2, iqx = (int) Math.round(qx), iqz = (int) Math.round(qz);
            for (int dx = -rad; dx <= rad && !near; dx++) for (int dz = -rad; dz <= rad && !near; dz++) { long c = CityPlan.cell(iqx + dx, iqz + dz); if (dx * dx + dz * dz <= rad * rad && plan.street.containsKey(c) && !rowCells.contains(c) && plan.kinds.value(c) != 2) near = true; }
            if (near) continue;
            double x = r.x[i] + nx * s * w, z = r.z[i] + nz * s * w;
            if (!inside(x, z) || wet((int) Math.round(x), (int) Math.round(z))) continue;
            List<double[]> raw = new ArrayList<>();
            raw.add(new double[]{r.x[i], r.z[i]});
            raw.addAll(flow(x, z, Math.atan2(nz * s, nx * s), (gap + w + 2) / 3));   // to the next row out (its lanes go on from there, staggered)
            CityPlan.Street st = raw.size() < 6 ? null : buildable(anchored(1, raw, r.level[i], hw), 14);
            if (st == null || !lay(st, hw)) continue;
            out.add(plan.streets.get(plan.streets.size() - 1));
            i += gap - 6;
        }
        return out;
    }

    /** Steps of 3 inland, turning at most 0.12 a step toward the slope of the distance from the water. */
    private List<double[]> flow(double x, double z, double ang, int steps) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{x, z});
        for (int k = 0; k < steps; k++) {
            double gx = wd(x + 4, z) - wd(x - 4, z), gz = wd(x, z + 4) - wd(x, z - 4);
            if (Math.hypot(gx, gz) > 0.5 && Math.hypot(gx, gz) < 100) {
                double want = Math.atan2(gz, gx), diff = Math.atan2(Math.sin(want - ang), Math.cos(want - ang));
                ang += Math.max(-0.12, Math.min(0.12, diff));
            }
            double nx = x + Math.cos(ang) * 3, nz = z + Math.sin(ang) * 3;
            if (!inside(nx, nz) || !clear(nx, nz)) break;
            x = nx; z = nz;
            pts.add(new double[]{x, z});
            if (k > 2) {
                long c = CityPlan.cell((int) Math.round(x), (int) Math.round(z));
                if (plan.street.containsKey(c) && !rowCells.contains(c)) break;
            }
        }
        return pts;
    }

    /**
     * A street whose levels meet every street it crosses: smoothed and sampled as usual, then each sample on a street already laid
     * held within a block of that street's level, the rest following the ground within the grade; it ends before a crossing
     * it cannot meet in grade, a cliff or the water. Null when too short.
     */
    private CityPlan.Street anchored(int kind, List<double[]> raw, int lev, int hw) {
        CityPlan.Street st = street(kind, raw, lev);
        if (st == null) return null;
        int n = st.n(), w = hw + p.pavement;
        double g0 = p.mut(CityParams.MUT_NO_GRADE) ? 99 : grade;
        double[] lo = new double[n], hi = new double[n], gr = new double[n];
        for (int i = 0; i < n; i++) {
            Integer a = i == 0 ? Integer.valueOf(lev) : plan.street.get(CityPlan.cell((int) Math.round(st.x[i]), (int) Math.round(st.z[i])));
            lo[i] = a == null ? -1e9 : a - (i == 0 ? 0 : 1);     // within a block of a street it crosses (lay joins a step of one)
            hi[i] = a == null ? 1e9 : a + (i == 0 ? 0 : 1);
            double sum = 0; int c = 0;
            for (int k = Math.max(0, i - 6); k <= Math.min(n - 1, i + 6); k++) { sum += Math.max(g((int) Math.round(st.x[k]), (int) Math.round(st.z[k])), sea + 1); c++; }
            gr[i] = sum / c;
        }
        // forward: what can be reached from the start; the first sample that cannot ends the street (clear of that crossing)
        int end = n;
        for (int i = 1; i < n; i++) {
            lo[i] = Math.max(lo[i], lo[i - 1] - g0);
            hi[i] = Math.min(hi[i], hi[i - 1] + g0);
            if (lo[i] > hi[i] + 1e-9) { end = i - w - 2; break; }
        }
        if (end < 12) return null;
        for (int i = end - 2; i >= 0; i--) { lo[i] = Math.max(lo[i], lo[i + 1] - g0); hi[i] = Math.min(hi[i], hi[i + 1] + g0); }
        int[] level = new int[end];
        double prev = lev;
        for (int i = 0; i < end; i++) {
            double v = i == 0 ? lev : Math.min(Math.min(hi[i], prev + g0), Math.max(Math.max(lo[i], prev - g0), gr[i]));
            prev = v;
            level[i] = (int) Math.floor(v + 0.5);
        }
        int cut = end;
        for (int i = 0; i < end; i++) if (Math.abs(level[i] - g((int) Math.round(st.x[i]), (int) Math.round(st.z[i]))) > p.streetCut) { cut = i; break; }
        if (cut < 12) return null;
        return new CityPlan.Street(st.kind, java.util.Arrays.copyOf(st.x, cut), java.util.Arrays.copyOf(st.z, cut), java.util.Arrays.copyOf(st.dx, cut), java.util.Arrays.copyOf(st.dz, cut), java.util.Arrays.copyOf(level, cut));
    }

    /**
     * CITY-8 river towns on real hills: a street is laid only as far as houses can stand beside it. A sample is buildable where
     * the ground on one side (8, 12 and 16 blocks out) lies within a house's foundation of the street's level; the street ends
     * before the first {@code run} unbuildable samples in a row (a row along a steep valley side, a lane up a bluff), null when
     * what is left is too short.
     */
    private CityPlan.Street buildable(CityPlan.Street st, int run) {
        if (st == null) return null;
        int bad = 0;
        for (int i = 0; i < st.n(); i++) {
            boolean ok = false;
            for (int s = -1; s <= 1 && !ok; s += 2) {
                boolean side = true;
                for (int l : new int[]{8, 12, 16}) {
                    int x = (int) Math.round(st.x[i] - st.dz[i] * s * l), z = (int) Math.round(st.z[i] + st.dx[i] * s * l), gr = g(x, z);
                    if (!inside(x, z) || water(x, z) || gr - st.level[i] > p.maxCut - 1 || st.level[i] - gr > p.maxFill - 1) side = false;
                }
                ok = side;
            }
            bad = ok ? 0 : bad + 1;
            if (bad >= run && i > 6) {
                int end = i - bad + 1;
                if (end < 12) return null;
                return new CityPlan.Street(st.kind, java.util.Arrays.copyOf(st.x, end), java.util.Arrays.copyOf(st.z, end), java.util.Arrays.copyOf(st.dx, end), java.util.Arrays.copyOf(st.dz, end), java.util.Arrays.copyOf(st.level, end));
            }
        }
        return st;
    }

    /** A lane from the street sample nearest the water down to the quay line, or null. */
    private CityPlan.Street connector(CityPlan.Street main, int hw, double dist) {
        int bi = -1;
        double bw = Double.MAX_VALUE;
        for (int i = 0; i < main.n(); i++) { double v = wd(main.x[i], main.z[i]); if (v < bw) { bw = v; bi = i; } }
        if (bi < 0 || bw <= dist || bw > p.radius * 0.8) return null;
        List<double[]> raw = new ArrayList<>();
        double x = main.x[bi], z = main.z[bi];
        raw.add(new double[]{x, z});
        for (int k = 0; k < 60 && wd(x, z) > dist - 2; k++) {
            double[] gr = wgrad(x, z);
            if (gr == null) break;
            double nx = x - gr[0] * 3, nz = z - gr[1] * 3;
            if (!inside(nx, nz) || !clear(nx, nz)) break;
            x = nx; z = nz;
            raw.add(new double[]{x, z});
        }
        if (wd(x, z) > dist || raw.size() < 4) return null;
        CityPlan.Street st = anchored(1, raw, main.level[bi], hw);
        if (st == null || !lay(st, hw)) return null;
        return plan.streets.get(plan.streets.size() - 1);
    }

    /**
     * Bridges from a quay to the far bank (three in a town, 40 apart) where the river runs square to an axis: the corridor reserved
     * at the quay's level, a street across and on into the far bank (whose rows start where it crosses their lines).
     */
    private List<CityPlan.Street> bridgesFrom(CityPlan.Street q, int hw) {
        List<CityPlan.Street> out = new ArrayList<>();
        for (int i = 12; i < q.n() - 12 && spans.size() < 3; i += 4) {
            double[] gr = wgrad(q.x[i], q.z[i]);
            if (gr == null) continue;
            double ax = -gr[0], az = -gr[1];
            int ux = Math.abs(ax) >= Math.abs(az) ? (int) Math.signum(ax) : 0, uz = ux == 0 ? (int) Math.signum(az) : 0;
            if (ax * ux + az * uz < 0.88 || Math.abs(q.dx[i] * ux + q.dz[i] * uz) > 0.45) continue;   // the river and the quay run across the axis
            boolean spaced = true;
            for (int[] sp0 : spans) if (Math.hypot(sp0[0] - q.x[i], sp0[1] - q.z[i]) < 60) spaced = false;
            if (!spaced) continue;
            double ang = Math.atan2(uz, ux);
            double[] land = span(q.x[i], q.z[i], ang);
            if (land == null) continue;
            int[] sp = spans.get(spans.size() - 1);
            if (Math.hypot(land[0] - cx, land[1] - cz) > p.radius - 12) { unspan(sp, "far bank at the edge"); continue; }   // no room for a town over there
            List<double[]> raw = new ArrayList<>();
            raw.add(new double[]{q.x[i], q.z[i]});
            int hops = (int) Math.ceil(Math.hypot(land[0] - q.x[i], land[1] - q.z[i]) / 3.0);
            for (int s = 1; s <= hops; s++) raw.add(new double[]{q.x[i] + (land[0] - q.x[i]) * s / hops, q.z[i] + (land[1] - q.z[i]) * s / hops});
            List<double[]> on = flow(land[0], land[1], ang, p.radius / 2);
            for (int k = 1; k < on.size(); k++) raw.add(on.get(k));
            CityPlan.Street st = anchored(1, raw, q.level[i], hw);
            if (st == null || !lay(st, hw)) { unspan(sp, st == null ? "no street" : "not laid"); continue; }
            out.add(plan.streets.get(plan.streets.size() - 1));
            i += 30;
        }
        return out;
    }

    private void unspan(int[] sp, String why) {
        int w = p.streetHalf + p.pavement;
        for (int kk = 0; kk <= sp[4]; kk++)
            for (int l = -w - 1; l <= w + 1; l++) { long c = CityPlan.cell(sp[0] + sp[2] * kk - sp[3] * l, sp[1] + sp[3] * kk + sp[2] * l); spanLevel.remove(c); spanDeck.remove(c); }
        spans.remove(sp);
        plan.log.add("bridge at " + sp[0] + "," + sp[1] + " dropped: " + why);
    }

    /** The side streets off a street, staggered between its two sides, a cross street closing each block (CITY-4); where = samples. */
    private void comb(CityPlan.Street main, int centre, int hw, List<CityPlan.Street> sides, List<CityPlan.Street> cross, java.util.function.IntPredicate where) {
        if (sqR > 0 && centre >= 0) {
            // CITY-24: the capital's side streets every branchEvery from its square both ways, both sides alike (the square's cross
            // avenue is the middle one): blocks square to the square, none lost beside it
            for (int s = -1; s <= 1; s += 2)
                for (int dir = -1; dir <= 1; dir += 2) {
                    CityPlan.Street prev = null;
                    for (int k = 1; ; k++) {
                        int i = centre + dir * k * p.branchEvery;
                        if (i < 12 || i >= main.n() - 12) break;
                        if (where != null && !where.test(i)) { prev = null; continue; }
                        CityPlan.Street b = branch(main, i, s, hw);
                        if (b == null || crowded(b, hw) || !lay(b, hw)) { prev = null; continue; }
                        CityPlan.Street laid = plan.streets.get(plan.streets.size() - 1);
                        sides.add(laid);
                        if (prev != null && !p.mut(CityParams.MUT_SPARSE)) { CityPlan.Street c = crossStreet(prev, laid, hw); if (c != null && !crowded(c, hw) && lay(c, hw)) cross.add(plan.streets.get(plan.streets.size() - 1)); }
                        prev = laid;
                    }
                }
            return;
        }
        // side streets staggered between the two sides (a comb of crossings on flat ground looked like a grid of ribs)
        for (int s = -1; s <= 1; s += 2) {
            CityPlan.Street prev = null;
            for (int i = 12 + (s > 0 ? p.branchEvery / 2 : 0); i < main.n() - 12; i += p.branchEvery + rng.nextInt(7) - 3) {
                if (Math.abs(i - centre) < (sqR > 0 ? sqR + 6 : p.plaza + 3)) continue;   // CITY-24: the houses round the square keep their ground
                if (where != null && !where.test(i)) { prev = null; continue; }
                CityPlan.Street b = branch(main, i, s, hw);
                if (b == null || crowded(b, hw) || shoreCrowded(b, hw) || !lay(b, hw)) continue;
                CityPlan.Street laid = plan.streets.get(plan.streets.size() - 1);
                sides.add(laid);
                // CITY-4 blocks: a cross street joins this side street's far end to the previous one's, closing a block
                if (prev != null && !p.mut(CityParams.MUT_SPARSE)) { CityPlan.Street c = crossStreet(prev, laid, hw); if (c != null && !crowded(c, hw) && lay(c, hw)) cross.add(plan.streets.get(plan.streets.size() - 1)); }
                prev = laid;
            }
        }
    }

    /**
     * CITY-40 (v46; user 11-15 "我觉得你还是要继续精进": the capital's street walls 51 % built, its outer grid's blocks a single row of
     * houses deep - each facing one street, its back gardens on the next): the grid off the main street, off every radial and on out
     * from the cross streets came from several combs over the same ground, their streets 17-30 apart where a block of two rows of
     * houses back to back takes BLOCK_DEPTH. A side or cross street of a comb is not laid when, over half its length, another street
     * runs alongside it nearer than that (centre to centre): the block stays whole, the street beside it takes houses on both sides.
     * The capital's alone: a market town's one comb off its main street has no such overlap, and there the street dropped was the
     * checks' coast town's way down to its shore (no quay street, no second haven, no lighthouse after it).
     */
    static final int BLOCK_DEPTH = 34;

    /** CITY-46 (v51): the streets 4 wider, a block between two of them as deep as before. */
    private int blockDepth() {
        return p.version >= 51 ? BLOCK_DEPTH + 4 : BLOCK_DEPTH;
    }
    /** CITY-40: turned houses whose door stands in a bay (the log's "door bays"). */
    private int doorBays;

    private boolean crowded(CityPlan.Street st, int hw) {
        if (p.version < 46 || !p.capital || p.mut(CityParams.MUT_THIN_BLOCKS)) return false;
        int w = half(st, hw) + p.pavement, near = 0, n = 0;
        for (int i = w + 6; i < st.n() - 3; i += 3) {
            n++;
            boolean hit = false;
            for (int side = -1; side <= 1 && !hit; side += 2)
                for (int k = w + 2; k <= blockDepth() - w && !hit; k++)
                    if (plan.street.containsKey(CityPlan.cell((int) Math.round(st.x[i] - st.dz[i] * side * k), (int) Math.round(st.z[i] + st.dx[i] * side * k)))) hit = true;
            if (hit) near++;
        }
        return n > 0 && near * 2 > n;
    }

    /**
     * CITY-46 (v51): a sea town's side street that runs, over half its length, nearer the water than its quay street (laid later,
     * along the shore: a row of quay, the street itself) and a haven behind that (26 deep) and its own half need: not laid. The
     * streets 4 wider and 44 apart, the coast town's last side street stood 18 from its quay street and the haven had no room
     * (in v50 it stood 45 from the shore, as this asks).
     */
    private boolean shoreCrowded(CityPlan.Street st, int hw) {
        if (p.version < 51 || p.mut(CityParams.MUT_NARROW_STREETS) || p.mut(CityParams.MUT_NO_WATERFRONT) || !seaTown || riverTown || port != null) return false;
        int w = hw + p.pavement, room = 2 + (2 * w + 1) + 26 + w, near = 0, n = 0;
        for (int i = w + 6; i < st.n() - 3; i += 3) {
            n++;
            if (wd(st.x[i], st.z[i]) < room) near++;
        }
        return n > 0 && near * 2 > n;
    }

    /**
     * From each of these cross streets, side streets on outward (away from the main street; in a river town away from the water),
     * a cross street closing each new block; up to 16 streets.
     */
    private int rings(List<CityPlan.Street> from, CityPlan.Street main, int hw, List<CityPlan.Street> sides, List<CityPlan.Street> cross, boolean river) {
        int added = 0, cap = sqR > 0 ? RING_CAP : 16;           // CITY-24: the capital's many blocks
        for (CityPlan.Street cs : from) {
            if (added >= cap) break;
            int mid = cs.n() / 2;
            double nx = -cs.dz[mid], nz = cs.dx[mid];
            int out;
            if (river) {
                double[] gr = wgrad(cs.x[mid], cs.z[mid]);
                if (gr == null) continue;
                out = nx * gr[0] + nz * gr[1] >= 0 ? 1 : -1;
            } else if (sqR > 0) {
                out = ((cs.x[mid] - sqX) * nx + (cs.z[mid] - sqZ) * nz) >= 0 ? 1 : -1;   // CITY-24: away from the square (streets leave it every way)
            } else {
                // outward: the side away from the main street's nearest point
                int mi = nearest(main, cs.x[mid], cs.z[mid]);
                out = ((cs.x[mid] - main.x[mi]) * nx + (cs.z[mid] - main.z[mi]) * nz) >= 0 ? 1 : -1;
            }
            CityPlan.Street prev = null;
            for (int i = 6; i < cs.n() - 6 && added < cap; i += p.branchEvery) {
                if (Math.hypot(cs.x[i] - cx, cs.z[i] - cz) > p.radius - 35) continue;   // no room for a block beyond it
                CityPlan.Street b = river ? branch(cs, i, out, hw, Math.atan2(nz * out, nx * out), p.branchEvery / 3 + 1) : branch(cs, i, out, hw);
                if (b == null || crowded(b, hw) || shoreCrowded(b, hw) || !lay(b, hw)) continue;
                CityPlan.Street laid = plan.streets.get(plan.streets.size() - 1);
                sides.add(laid);
                added++;
                if (prev != null) { CityPlan.Street c2 = crossStreet(prev, laid, hw); if (c2 != null && !crowded(c2, hw) && lay(c2, hw)) { cross.add(plan.streets.get(plan.streets.size() - 1)); added++; } }
                prev = laid;
            }
        }
        return added;
    }

    /** A river quay's works: the quay between the street and the water, barges along it, cranes once everything else stands. */
    private void riverWorks(CityPlan.Street q, int hw) {
        if (p.mut(CityParams.MUT_NO_WATERFRONT)) return;
        quayAlong(q, hw);
        bargesAlong(q, hw);
        later.add(() -> cranesAlong(q, hw));
    }

    /**
     * The quay between a winding quay street and the water: every cross-section from the water-side pavement out to the water
     * (only those that reach it) paved at the pavement's level, the cell on the water a stone quay wall with bollards and lamps,
     * lime trees in the second row, a bench now and then, a green where the shore bends away (beyond 5 rows).
     */
    private void quayAlong(CityPlan.Street q, int hw) {
        int w = hw + p.pavement;
        Map<Long, int[]> cells = new HashMap<>();      // cell -> {level, row, sample}
        for (int i2 = 0; i2 < 2 * q.n() - 1; i2++) {
            int i = i2 / 2, j = Math.min(q.n() - 1, i + 1);
            double f = (i2 & 1) * 0.5;
            double sx = q.x[i] + (q.x[j] - q.x[i]) * f, sz = q.z[i] + (q.z[j] - q.z[i]) * f;
            double ddx = q.dx[i] + (q.dx[j] - q.dx[i]) * f, ddz = q.dz[i] + (q.dz[j] - q.dz[i]) * f, dl = Math.hypot(ddx, ddz);
            double nx = -ddz / dl, nz = ddx / dl;
            int s = wd(sx + nx * (w + 2), sz + nz * (w + 2)) < wd(sx - nx * (w + 2), sz - nz * (w + 2)) ? 1 : -1;
            Integer pl = plan.street.get(CityPlan.cell((int) Math.round(sx + nx * s * w), (int) Math.round(sz + nz * s * w)));
            if (pl == null) continue;
            List<Long> col = new ArrayList<>();
            boolean reached = false;
            for (int l = w + 1; l <= w + 10; l++) {
                int x = (int) Math.round(sx + nx * s * l), z = (int) Math.round(sz + nz * s * l);
                long c = CityPlan.cell(x, z);
                if (water(x, z)) { reached = true; break; }
                if (cells.containsKey(c) || col.contains(c)) continue;
                if (plan.street.containsKey(c) || taken.contains(c) || lots.contains(c) || !inside(x, z) || wet(x, z) || Math.abs(g(x, z) - pl) > 4) break;
                col.add(c);
            }
            if (!reached) continue;
            for (int k = 0; k < col.size(); k++) cells.put(col.get(k), new int[]{pl, k, i});
        }
        // only what joins the street (4-neighbours, a step of at most one)
        Set<Long> reach = new HashSet<>();
        ArrayDeque<Long> fq = new ArrayDeque<>();
        for (Map.Entry<Long, int[]> e : cells.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { Integer m = plan.street.get(CityPlan.cell(x + d[0], z + d[1])); if (m != null && Math.abs(m - e.getValue()[0]) <= 1 && reach.add(e.getKey())) { fq.add(e.getKey()); break; } }
        }
        while (!fq.isEmpty()) {
            long c = fq.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = cells.get(c)[0];
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + d[0], z + d[1]); int[] mv = cells.get(m); if (mv != null && Math.abs(mv[0] - lev) <= 1 && reach.add(m)) fq.add(m); }
        }
        Set<String> furnished = new HashSet<>();
        for (long c : reach) {
            int[] v = cells.get(c);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = v[0], row = v[1], i = v[2];
            boolean edge = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (water(x + d[0], z + d[1])) edge = true;
            int ground = g(x, z);
            for (int y = Math.min(ground, lev) - (edge ? 3 : 0); y < lev; y++) if (y > ground - (edge ? 4 : 1)) plan.set(x, y, z, edge ? (y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks") : "minecraft:dirt");
            boolean green = !edge && row >= 5;
            plan.set(x, lev, z, edge ? "minecraft:smooth_stone" : green ? "minecraft:grass_block[snowy=false]" : pick(x, z, "minecraft:cobblestone", "minecraft:andesite", "minecraft:cobblestone", "minecraft:stone_bricks"));
            for (int y = lev + 1; y <= Math.max(ground, lev) + 5; y++) plan.set(x, y, z, CityPlan.AIR);
            putStreet(c, lev);
            plan.kinds.putValue(c, 1);
            plan.quayCells.add(c);
            h.put(c, lev); fixed.put(c, lev); taken.add(c);
            int k = Math.floorMod(i, 14);
            if (edge && (k == 3 || k == 10) && furnished.add("b" + i)) plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall");          // mooring bollard
            else if (edge && k == 7 && furnished.add("l" + i)) { plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall"); plan.set(x, lev + 2, z, "minecraft:polished_blackstone_wall"); plan.set(x, lev + 3, z, "minecraft:lantern[hanging=false]"); }
            else if (!edge && row == 1 && k == 0 && furnished.add("t" + i)) tree(x, lev + 1, z);
            else if (green && Math.floorMod(x * 31 + z * 17, 11) == 0) plan.set(x, lev + 1, z, pick(x, z, "minecraft:flowering_azalea", "minecraft:red_tulip", "minecraft:white_tulip", "minecraft:azalea"));
            else if (!edge && row == 1 && k == 7 && furnished.add("s" + i)) {
                double[] gr = wgrad(x, z);
                if (gr != null) plan.set(x, lev + 1, z, "minecraft:spruce_stairs[facing=" + compass(gr[0], gr[1]) + ",half=bottom]");   // a bench looking at the river
            }
        }
    }

    /**
     * Barges along a winding quay where it runs straight along an axis for a barge's length: moored a block off the quay wall
     * with 8 blocks of the river left open beyond them, never under a bridge.
     */
    private void bargesAlong(CityPlan.Street q, int hw) {
        int w = hw + p.pavement, len = 15, beam = 5;
        for (int i = 8; i + len < q.n() - 4; i += 3) {
            int mid = i + len / 2;
            int ax = Math.abs(q.dx[mid]) >= Math.abs(q.dz[mid]) ? (q.dx[mid] >= 0 ? 1 : -1) : 0, az = ax == 0 ? (q.dz[mid] >= 0 ? 1 : -1) : 0;
            boolean straight = true;
            for (int k = i; k <= i + len && straight; k++) if (q.dx[k] * ax + q.dz[k] * az < 0.92) straight = false;
            if (!straight) continue;
            double[] gr = wgrad(q.x[mid], q.z[mid]);
            if (gr == null) continue;
            int bx = -az, bz = ax;
            if (gr[0] * bx + gr[1] * bz > 0) { bx = -bx; bz = -bz; }   // toward the water
            int ox = (int) Math.round(q.x[i]), oz = (int) Math.round(q.z[i]);
            int v0 = Integer.MIN_VALUE;
            boolean ok = true;
            for (int u = 0; u < len && ok; u++) {
                int near = -1;
                for (int v = w; v <= w + 16 && near < 0; v++) if (water(ox + ax * u + bx * v, oz + az * u + bz * v)) near = v;
                if (near < 0) ok = false; else v0 = Math.max(v0, near);
            }
            if (!ok) continue;
            v0 += 1;
            for (int u = 0; u < len && ok; u++)
                for (int b = 0; b < beam + 8 && ok; b++) {
                    int x = ox + ax * u + bx * (v0 + b), z = oz + az * u + bz * (v0 + b);
                    long c = CityPlan.cell(x, z);
                    if (!inside(x, z) || !water(x, z) || spanLevel.containsKey(c) || plan.harbour.contains(c)) ok = false;
                    else if (b < beam && (reserved.contains(c) || plan.street.containsKey(c) || t.water(x, z) - t.ground(x, z) < 2)) ok = false;
                }
            if (!ok) continue;
            drawBarge(ox, oz, ax, az, bx, bz, v0, len, beam);
            i += len + 12;
        }
    }

    /** A Rhine barge: u along (ax, az) from (ox, oz), its beam from v0 along (bx, bz); hull, hatch covers, wheelhouse aft, flag. */
    private void drawBarge(int ox, int oz, int ax, int az, int bx, int bz, int v0, int len, int beam) {
        drawBarge(ox, oz, ax, az, bx, bz, v0, len, beam, Integer.MIN_VALUE);
    }

    /** ws: the water surface (a dug haven's), or MIN_VALUE for the river's own under the barge. */
    private void drawBarge(int ox, int oz, int ax, int az, int bx, int bz, int v0, int len, int beam, int ws0) {
        int ws = ws0;
        if (ws == Integer.MIN_VALUE) for (int k = 0; k < len; k++) for (int b = 0; b < beam; b++) ws = Math.max(ws, t.water(ox + ax * k + bx * (v0 + b), oz + az * k + bz * (v0 + b)));
        for (int k = 0; k < len; k++) {
            boolean bow = k < 2, stern = k >= len - 4;
            for (int b = 0; b < beam; b++) {
                if (bow && (b == 0 || b == beam - 1)) continue;
                int x = ox + ax * k + bx * (v0 + b), z = oz + az * k + bz * (v0 + b);
                boolean rim = b == 0 || b == beam - 1 || k == 0 || k == len - 1 || (bow && (b == 1 || b == beam - 2));
                plan.set(x, ws - 1, z, "minecraft:black_concrete");
                plan.set(x, ws, z, rim ? "minecraft:black_concrete" : "minecraft:spruce_planks");
                plan.set(x, ws + 1, z, rim ? "minecraft:red_concrete" : stern ? "minecraft:air" : "minecraft:spruce_trapdoor[facing=north,half=bottom,open=false]");
                if (stern && !rim && k >= len - 3) {
                    for (int y = ws + 1; y <= ws + 2; y++) plan.set(x, y, z, b == 2 ? "minecraft:white_concrete" : "minecraft:glass_pane");
                    plan.set(x, ws + 3, z, "minecraft:dark_oak_slab[type=bottom]");
                }
                plan.harbour.add(CityPlan.cell(x, z));
            }
        }
        int sx = ox + ax * (len - 3) + bx * (v0 + 2), sz = oz + az * (len - 3) + bz * (v0 + 2);
        plan.set(sx, ws + 4, sz, "minecraft:polished_blackstone_wall");
        int fx = ox + ax * (len - 1) + bx * (v0 + 2), fz = oz + az * (len - 1) + bz * (v0 + 2);
        plan.set(fx, ws + 2, fz, "minecraft:dark_oak_fence");
        plan.set(fx, ws + 3, fz, "minecraft:dark_oak_fence");
        plan.set(fx, ws + 4, fz, "minecraft:red_wall_banner[facing=" + compass(ax, az) + "]");
        plan.barges++;
    }

    /**
     * A haven on a river quay (Wijnhaven / Leuvehaven type, user 11-03 "做你提出来的东西"; the river town's quays wind, so it is
     * turned with them): beside a lane where it leaves the quay, a basin 12-18 along the quay and 18 inland of it is dug out,
     * open to the river through the quay (its street crosses the mouth on a deck); the lane becomes the haven's quay, a barge lies
     * in it. The one nearest the centre that has room.
     */
    private void havenAlong(List<CityPlan.Street> quays, int hw) {
        if (p.mut(CityParams.MUT_NO_WATERFRONT)) return;
        int w = hw + p.pavement, len = 18, reach = w + 16;
        // streets leaving a quay inland: a carriageway just beyond its inland pavement (the middle sample of each)
        List<Object[]> order = new ArrayList<>();
        for (CityPlan.Street q : quays) {
            int run = 0;
            for (int j = 6; j < q.n() - 6; j++) {
                double[] gr = wgrad(q.x[j], q.z[j]);
                int s = gr == null ? 0 : (-q.dz[j] * gr[0] + q.dx[j] * gr[1]) >= 0 ? 1 : -1;
                Integer k = s == 0 ? null : plan.kinds.value(CityPlan.cell((int) Math.round(q.x[j] - q.dz[j] * s * (w + 3)), (int) Math.round(q.z[j] + q.dx[j] * s * (w + 3))));
                if (k != null && k == 0) { run++; continue; }
                if (run > 0) order.add(new Object[]{q, j - 1 - run / 2, s});
                run = 0;
            }
        }
        order.sort((a, b) -> Double.compare(Math.hypot(((CityPlan.Street) a[0]).x[(int) a[1]] - cx, ((CityPlan.Street) a[0]).z[(int) a[1]] - cz), Math.hypot(((CityPlan.Street) b[0]).x[(int) b[1]] - cx, ((CityPlan.Street) b[0]).z[(int) b[1]] - cz)));
        String why = "";
        for (Object[] ql : order) {
            CityPlan.Street q = (CityPlan.Street) ql[0];
            int j = (int) ql[1], s = (int) ql[2];
            double tl = Math.hypot(q.dx[j], q.dz[j]), tx = q.dx[j] / tl, tz = q.dz[j] / tl, nx = -tz * s, nz = tx * s;
            Integer lev = plan.street.get(CityPlan.cell((int) Math.round(q.x[j]), (int) Math.round(q.z[j])));
            if (lev == null) continue;
            for (int side = -1; side <= 1; side += 2)
                for (int width = 18; width >= 12; width -= 3) {
                    double ax = tx * side, az = tz * side;
                    CityAngled.Frame f = new CityAngled.Frame(q.x[j] + ax * (w + 1) - nx * reach, q.z[j] + az * (w + 1) - nz * reach, ax, az, nx, nz, width, reach + w + 1 + len);
                    Set<Long> dig = new HashSet<>(), deck = new HashSet<>();
                    boolean ok = true, open = false;
                    int ws = Integer.MIN_VALUE;
                    for (long c : f.cells()) {
                        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                        double v = f.v(x, z) - reach;            // inland of the quay street's middle
                        if (water(x, z)) { open = true; ws = Math.max(ws, t.water(x, z)); continue; }
                        if (!inside(x, z) || t.blocked(x, z) || lots.contains(c) || spanLevel.containsKey(c)) { ok = false; why = !inside(x, z) ? "edge" : spanLevel.containsKey(c) ? "bridge" : "lot"; break; }
                        if (plan.street.containsKey(c) && !plan.quayCells.contains(c)) {
                            if (Math.abs(v) <= w + 2) { deck.add(c); continue; }   // the quay street over the mouth
                            ok = false; why = "street"; break;
                        }
                        if (!plan.quayCells.contains(c) && (taken.contains(c) || Math.abs(g(x, z) - lev) > 6)) { ok = false; why = "inland"; break; }
                        dig.add(c);
                    }
                    if (!ok || !open || dig.size() < width * len / 2) { if (ok) why = "shut"; continue; }
                    int floor = ws - 3;
                    Set<Long> basin = new HashSet<>(dig);
                    basin.addAll(deck);
                    for (long c : dig) {
                        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                        boolean wall = false;
                        for (int[] d : CityAngled.STEP) { long m = CityPlan.cell(x + d[0], z + d[1]); if (!basin.contains(m) && !water(x + d[0], z + d[1])) wall = true; }
                        int top = Math.max(g(x, z), lev) + 6;
                        for (int y = floor - 1; y <= top; y++) plan.set(x, y, z, y < floor ? "minecraft:stone_bricks" : y <= ws ? (wall ? "minecraft:mossy_stone_bricks" : "minecraft:water") : (wall && y <= lev ? "minecraft:stone_bricks" : CityPlan.AIR));
                        if (wall) {
                            plan.set(x, lev, z, "minecraft:smooth_stone");
                            if (Math.floorMod(x * 3 + z * 5, 7) == 0) plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall");
                            putStreet(c, lev); plan.kinds.putValue(c, 1); plan.quayCells.add(c);
                            taken.add(c); h.put(c, lev); fixed.put(c, lev);
                            continue;
                        }
                        plan.haven.add(c);
                        taken.add(c);
                        plan.quay.remove(c);
                        removeStreet(c);
                        plan.streetKind.remove(c);
                    }
                    for (long c : deck) {                          // the quay street over the mouth: a deck on the water
                        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), sl = plan.street.get(c);
                        for (int y = floor - 1; y <= sl - 2; y++) plan.set(x, y, z, y < floor ? "minecraft:stone_bricks" : y <= ws ? "minecraft:water" : CityPlan.AIR);
                        plan.set(x, sl - 1, z, "minecraft:stone_bricks");
                        plan.bridge.add(c);
                    }
                    // a barge in it, along whichever axis it fits
                    outer:
                    for (long c : plan.haven)
                        for (int[] a : new int[][]{{1, 0, 0, 1}, {1, 0, 0, -1}, {0, 1, 1, 0}, {0, 1, -1, 0}}) {
                            int ox = CityPlan.cellX(c), oz = CityPlan.cellZ(c);
                            boolean fits = true;
                            for (int k = 0; k < 15 && fits; k++) for (int b = 0; b < 5 && fits; b++) if (!dig.contains(CityPlan.cell(ox + a[0] * k + a[2] * b, oz + a[1] * k + a[3] * b)) || !plan.haven.contains(CityPlan.cell(ox + a[0] * k + a[2] * b, oz + a[1] * k + a[3] * b))) fits = false;
                            if (fits) { drawBarge(ox, oz, a[0], a[1], a[2], a[3], 0, 15, 5, ws); break outer; }
                        }
                    // quay paving the basin cut off from the streets (a strip beyond it) is paving, not street
                    Set<Long> seen = new HashSet<>();
                    ArrayDeque<Long> fq = new ArrayDeque<>();
                    CityPlan.Street m0 = plan.streets.get(0);
                    long start = CityPlan.cell((int) Math.round(m0.x[0]), (int) Math.round(m0.z[0]));
                    if (plan.street.containsKey(start)) { seen.add(start); fq.add(start); }
                    while (!fq.isEmpty()) {
                        long c = fq.poll();
                        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), l0 = plan.street.get(c);
                        for (int[] d : CityAngled.STEP) { long m = CityPlan.cell(x + d[0], z + d[1]); Integer ml = plan.street.get(m); if (ml != null && Math.abs(ml - l0) <= 1 && seen.add(m)) fq.add(m); }
                    }
                    if (!seen.isEmpty()) for (long c : new ArrayList<>(plan.street.keySet())) if (!seen.contains(c) && plan.quayCells.contains(c)) { removeStreet(c); plan.streetKind.remove(c); }
                    plan.log.add("haven " + width + " x " + len + " beside a lane off the quay at " + (int) (q.x[j] - cx) + "," + (int) (q.z[j] - cz));
                    return;
                }
        }
        plan.log.add("haven: no room beside a lane off a quay (" + why + ")");
    }

    /** Quay cranes on a winding quay every 36 samples or so, their jib along the axis nearest the water's direction. */
    private void cranesAlong(CityPlan.Street q, int hw) {
        int w = hw + p.pavement;
        for (int i = 16; i < q.n() - 8; i++) {
            double[] gr = wgrad(q.x[i], q.z[i]);
            if (gr == null) continue;
            int ex = Math.abs(gr[0]) >= Math.abs(gr[1]) ? (gr[0] > 0 ? -1 : 1) : 0, ez = ex == 0 ? (gr[1] > 0 ? -1 : 1) : 0;
            // the quay's edge cell along the axis toward the water
            int x = -1, z = -1;
            boolean found = false;
            for (int v = w + 1; v <= w + 12 && !found; v++) {
                int qx = (int) Math.round(q.x[i]) + ex * v, qz = (int) Math.round(q.z[i]) + ez * v;
                if (water(qx + ex, qz + ez)) { x = qx; z = qz; found = true; }
            }
            Integer lev0 = found ? plan.street.get(CityPlan.cell(x, z)) : null;
            // CITY-21 §11 (mc-river-hills, NullPointerException): a quay cell need not be street - a haven's wall, or paving the basin
            // cut off from the streets - and a crane stands only on the quay street
            if (!found || !plan.quayCells.contains(CityPlan.cell(x, z)) || lev0 == null) continue;
            boolean ok = true;
            for (int k = -1; k <= 6 && ok; k++) {
                long jc = CityPlan.cell(x + ex * k, z + ez * k);
                Integer kind = plan.kinds.value(jc);
                if ((k > 0 && (plan.harbour.contains(jc) || !water(x + ex * k, z + ez * k))) || (kind != null && kind != 1 && kind != 3)) ok = false;   // over open water, never over a carriageway
                if (k <= 0 && plan.get(x + ex * k, lev0 + 1, z + ez * k) != null && !CityPlan.AIR.equals(plan.get(x + ex * k, lev0 + 1, z + ez * k))) ok = false;
            }
            if (!ok) continue;
            craneAt(x, z, ex, ez, lev0);
            i += 36;
        }
    }

    /** The front of a lot stepped back from a winding street: each column of it in front of the lot paved down to the street. */
    private void stoep(int[] rect, int facing, int back, int lev) {
        CityHouses.Local l = new CityHouses.Local(rect, facing, 0);
        for (int u = 0; u < l.w; u++) {
            List<Long> col = new ArrayList<>();
            boolean reached = false;
            for (int v = -1; v >= -(back + 3); v--) {
                int x = l.x(u, v), z = l.z(u, v);
                long c = CityPlan.cell(x, z);
                Integer sl = plan.street.get(c);
                if (sl != null) { reached = Math.abs(sl - lev) <= 1; break; }
                if (!inside(x, z) || wet(x, z) || taken.contains(c) || lots.contains(c) || Math.abs(g(x, z) - lev) > 3) break;
                col.add(c);
            }
            if (reached) for (long c : col) pave(c, lev);
        }
    }

    /**
     * The tram line along a winding main street: each track a chain of cells two either side of the middle, joined at the corners
     * (each cell to the next by a side, not a corner), rails shaped straight or curved by the cells before and after them.
     */
    private int tramAlong(CityPlan.Street st, int hw) {
        hw = half(st, hw);                                       // CITY-32
        int rails = 0;
        for (int side = -1; side <= 1; side += 2) {
            List<List<int[]>> runs = new ArrayList<>();   // {x, z, sample}
            List<int[]> run = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (int i = 2; i < st.n() - 2; i++) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * 2 * side), z = (int) Math.round(st.z[i] + st.dx[i] * 2 * side);
                if (!run.isEmpty()) {
                    int[] pr = run.get(run.size() - 1);
                    if (pr[0] == x && pr[1] == z) continue;
                    int ddx = x - pr[0], ddz = z - pr[1];
                    if (Math.abs(ddx) == 1 && Math.abs(ddz) == 1) {   // a corner between: the one in the carriageway
                        Integer k1 = plan.kinds.value(CityPlan.cell(x, pr[1]));
                        int mx = k1 != null && k1 == 0 ? x : pr[0], mz = k1 != null && k1 == 0 ? pr[1] : z;
                        if (seen.add(CityPlan.cell(mx, mz))) run.add(new int[]{mx, mz, i});
                    } else if (Math.abs(ddx) + Math.abs(ddz) > 1) { runs.add(run); run = new ArrayList<>(); }
                }
                if (!seen.add(CityPlan.cell(x, z))) { runs.add(run); run = new ArrayList<>(); continue; }
                run.add(new int[]{x, z, i});
            }
            runs.add(run);
            for (List<int[]> r : runs) {
                boolean[] ok = new boolean[r.size()];
                for (int k = 0; k < r.size(); k++) {
                    long c = CityPlan.cell(r.get(k)[0], r.get(k)[1]);
                    Integer lev = plan.street.get(c), kind = plan.kinds.value(c);
                    if (lev == null || kind == null || kind != 0) continue;
                    String now = plan.get(r.get(k)[0], lev + 1, r.get(k)[1]);
                    ok[k] = now == null || CityPlan.AIR.equals(now);
                }
                for (int k = 0; k < r.size(); k++) {
                    if (!ok[k]) continue;
                    int x = r.get(k)[0], z = r.get(k)[1], lev = plan.street.get(CityPlan.cell(x, z));
                    boolean n = false, sth = false, e = false, wst = false;
                    for (int kk : new int[]{k - 1, k + 1}) {
                        if (kk < 0 || kk >= r.size() || !ok[kk]) continue;
                        int ox = r.get(kk)[0] - x, oz = r.get(kk)[1] - z;
                        if (Math.abs(ox) + Math.abs(oz) != 1) continue;
                        if (ox == 1) e = true; else if (ox == -1) wst = true; else if (oz == 1) sth = true; else if (oz == -1) n = true;
                    }
                    String shape = (n || sth) && (e || wst) ? (sth ? "south" : "north") + "_" + (e ? "east" : "west") : (n || sth) ? "north_south" : "east_west";
                    plan.set(x, lev + 1, z, "minecraft:rail[shape=" + shape + "]");
                    for (int y = lev + 2; y <= lev + 7; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, CityPlan.AIR);
                    int si = r.get(k)[2];
                    plan.formerTramLink(x, lev + 7, z, Math.abs(st.dx[si]) >= Math.abs(st.dz[si]));
                    rails++;
                }
            }
        }
        int w = hw + p.pavement;
        for (int i = 6; i < st.n() - 2; i += 12) {            // paired lamps on the pavements
            int lev0 = st.level[i];
            boolean acrossX = Math.abs(st.dz[i]) >= Math.abs(st.dx[i]);
            if (poleAtDoor(st, i, w, lev0)) continue;                 // CITY-15: no pole right before a door
            if (!spanHeld(st, i, w, lev0)) continue;                  // Keep original paired lamp positions.
            for (int l = -w; l <= w; l++) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * l), z = (int) Math.round(st.z[i] + st.dx[i] * l);
                long c = CityPlan.cell(x, z);
                if (Math.abs(l) == w) {
                    if (plan.kinds.value(c) == null || plan.kinds.value(c) != 1) continue;
                    if (plan.get(x, lev0 + 1, z) != null && !CityPlan.AIR.equals(plan.get(x, lev0 + 1, z))) continue;
                    for (int y = lev0 + 1; y <= lev0 + 8; y++) plan.set(x, y, z, "minecraft:polished_blackstone_wall");
                    plan.set(x, lev0 + 9, z, "minecraft:lantern[hanging=false]");
                } else if (plan.street.containsKey(c)) plan.formerTramLink(x, lev0 + 8, z, acrossX);
            }
        }
        return rails;
    }

    // ------------------------------------------------------------------ CITY-8 waterfronts: quays, barges, bridges, the far bank

    /** Open water (sea or river), not the naval base's reserve or someone's blocks. */
    private boolean water(int x, int z) {
        if (!plan.ponds.isEmpty() && plan.ponds.contains(CityPlan.cell(x, z))) return false;
        if (!airportZone.isEmpty() && airportZone.contains(CityPlan.cell(x, z))) return false;   // CITY-21 §11: water the airport filled is its ground
        return t.wet(x, z);
    }

    /**
     * CITY-8 (user 11-03 "还要做海滨城市和沿河城市"): a straight quay street (kade) along each shore the city reaches, the ground
     * between it and the water paved as a quay at street level with a stone quay wall, iron bollards and a row of lime trees
     * (Boompjes); barges moored along it; and on a river, a stone bridge from the quay to the far bank, where the city goes on
     * with a street of its own, side streets off it and a quay along that bank too. Quay and far-bank streets are returned for
     * their lots (quays get the harbour fronts).
     */
    /**
     * CITY-46 (v51): a quay street (at v along the shore from u0 to u1) with a town street behind it, over half its length, nearer
     * than its own paving, another's and a row of houses (QUAY_ROW) between: not laid, the street behind takes the shore. The streets
     * 4 wider, the estuary's south quay street ran 1 to 12 from the cross street behind it: neither had a house on that side (144
     * columns of frontage, 15 % of the town's, empty), as in v50 with 3 more.
     */
    private boolean quayCrowded(int px, int pz, int ex, int ez, int u0, int u1, int v, int w) {
        if (p.version < 51 || p.mut(CityParams.MUT_NARROW_STREETS)) return false;
        int near = 0, n = 0, room = 2 * w + 1 + QUAY_ROW;
        for (int u = u0; u <= u1; u += 3) {
            n++;
            for (int k = w + 2; k <= room; k++)
                if (plan.street.containsKey(CityPlan.cell(cx + px * u + ex * (v - k), cz + pz * u + ez * (v - k)))) { near++; break; }
        }
        return n > 0 && near * 2 > n;
    }

    /** CITY-46: the row of houses a quay street needs behind it (a house's core, the smallest about 10 deep). */
    static final int QUAY_ROW = 10;

    private void waterfronts(int hw, List<CityPlan.Street> quays, List<CityPlan.Street> farStreets) {
        int R = p.radius, w = hw + p.pavement;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int ex = d[0], ez = d[1], px = -ez, pz = ex;
            int[] near = new int[2 * R + 1], far = new int[2 * R + 1];
            for (int u = -R; u <= R; u++) {
                near[u + R] = -1; far[u + R] = -1;
                for (int v = 0; v <= R + 6; v++) {
                    int x = cx + px * u + ex * v, z = cz + pz * u + ez * v;
                    if (Math.hypot(x - cx, z - cz) > R + 4) break;
                    if (reserved.contains(CityPlan.cell(x, z))) break;
                    if (!water(x, z)) continue;
                    near[u + R] = v;
                    for (int v2 = v + 1; v2 <= v + p.bridgeSpan + 1; v2++) {
                        int x2 = cx + px * u + ex * v2, z2 = cz + pz * u + ez * v2;
                        if (!water(x2, z2)) { far[u + R] = v2; break; }
                    }
                    break;
                }
            }
            // CITY-8 (user 11-03 "根据河来定 建筑物在河两边"): every run of a continuous shore within the town gets its quay (a winding
            // river turns: each straight-enough stretch has its own), the longest first
            List<int[]> runs = new ArrayList<>();
            int a = -R;
            for (int u = -R; u <= R + 1; u++) {
                boolean ok = u <= R && near[u + R] >= w + 8 && near[u + R] <= R - 6 && (u == a || Math.abs(near[u + R] - near[u - 1 + R]) <= 6);
                if (!ok) { if (u - 1 - a >= 24) runs.add(new int[]{a, u - 1}); a = u + 1; }
            }
            runs.sort((r1, r2) -> (r2[1] - r2[0]) - (r1[1] - r1[0]));
            if (runs.isEmpty()) continue;
            for (int[] run : runs) {
            int bestA = run[0], bestB = run[1];
                int minNear = Integer.MAX_VALUE;
                for (int u = bestA; u <= bestB; u++) minNear = Math.min(minNear, near[u + R]);
                int vq = minNear - 2 - w;                         // at least one row of quay between the pavement and the water
                if (quayCrowded(px, pz, ex, ez, bestA + 2, bestB - 2, vq, w)) { plan.log.add("shore " + ex + "," + ez + ": quay street not laid (a street behind it, no row of houses between)"); continue; }
                CityPlan.Street q = quayStreet(px, pz, ex, ez, bestA + 2, bestB - 2, vq, hw);
                if (q == null) { plan.log.add("shore " + ex + "," + ez + ": quay street not laid (run " + bestA + ".." + bestB + " at " + vq + ")"); continue; }
                quays.add(q);
                apron(q, px, pz, ex, ez, near, bestA, bestB, vq, w, +1);
                // a river: the far bank within a bridge's span along most of the shore
                int farCount = 0;
                for (int u = bestA; u <= bestB; u++) if (far[u + R] > 0) farCount++;
                boolean river = farCount >= (bestB - bestA) * 2 / 3;
                haven(px, pz, ex, ez, near, bestA, bestB, vq, w);
                barges(px, pz, ex, ez, near, far, bestA, bestB, river);
                final int[] nearCopy = near.clone();
            final int cpx = px, cpz = pz, cex = ex, cez = ez, ca = bestA, cb = bestB, cvq = vq;
            later.add(() -> cranes(cpx, cpz, cex, cez, nearCopy, ca, cb, cvq, w));   // once every street and lot is in place
                if (!river) { lighthouse(px, pz, ex, ez, near, bestA, bestB, vq, w); continue; }
                if (!spans.isEmpty()) {                            // the streets already bridge it: the far bank's quay only
                    int maxFar0 = 0;
                    for (int k = bestA; k <= bestB; k++) if (far[k + R] > 0) maxFar0 = Math.max(maxFar0, far[k + R]);
                    int vf0 = maxFar0 + 2 + w;
                    CityPlan.Street fq0 = quayStreet(px, pz, ex, ez, bestA + 2, bestB - 2, vf0, hw);
                    if (fq0 != null) { quays.add(fq0); apron(fq0, px, pz, ex, ez, far, bestA, bestB, vf0, w, -1); }
                    plan.log.add("river: the streets already bridge it" + (fq0 != null ? ", far quay" : ""));
                    continue;
                }
                int[] ub = bridgeSite(px, pz, ex, ez, near, far, bestA, bestB, vq, w);
                if (ub == null) { plan.log.add("river: no bridge site"); continue; }
                int u = ub[0], landing = ub[1];
                if (R - landing < 40) { plan.log.add("river: far bank only " + (R - landing) + " deep inside the town, no bridge"); continue; }
                Integer lev = plan.street.get(CityPlan.cell(cx + px * u + ex * vq, cz + pz * u + ez * vq));
                if (lev == null) continue;
                if (p.version >= 55 && !quayClear(px, pz, ex, ez, u, vq + w + 1, landing, lev, w)) continue;
                bridge(px, pz, ex, ez, u, vq + w + 1, landing, lev, hw);
                // the city on the far bank: a street on from the bridge, its own quay, side streets
                List<double[]> raw = new ArrayList<>();
                raw.add(new double[]{cx + px * u + ex * (landing - 1), cz + pz * u + ez * (landing - 1)});
                LongPredicate avoid = streetLevels::containsKey;
                for (double[] pt : grow(cx + px * u + ex * landing, cz + pz * u + ez * landing, Math.atan2(ez, ex), Double.NaN, Double.NaN, p.branchSteps, avoid)) raw.add(pt);
                CityPlan.Street spine = raw.size() < 6 ? null : street(1, raw, lev);
                if (spine != null) spine = clip(spine, hw);
                if (spine == null || !lay(spine, hw)) { plan.log.add("river: bridge, no street on the far bank"); continue; }
                spine = plan.streets.get(plan.streets.size() - 1);
                farStreets.add(spine);
                int maxFar = 0;
                for (int k = bestA; k <= bestB; k++) if (far[k + R] > 0) maxFar = Math.max(maxFar, far[k + R]);
                int vf = maxFar + 2 + w;
                CityPlan.Street fq = quayStreet(px, pz, ex, ez, bestA + 2, bestB - 2, vf, hw);
                if (fq != null) {
                    quays.add(fq);
                    apron(fq, px, pz, ex, ez, far, bestA, bestB, vf, w, -1);
                }
                CityPlan.Street prev = null;
                for (int i = 12; i < spine.n() - 6; i += p.branchEvery) {
                    for (int sd = -1; sd <= 1; sd += 2) {
                        CityPlan.Street b = branch(spine, i, sd, hw);
                        if (b == null || !lay(b, hw)) continue;
                        farStreets.add(plan.streets.get(plan.streets.size() - 1));
                    }
                }
                plan.log.add("river: bridge at " + u + " (" + (landing - vq - w - 1) + " long), far bank streets " + farStreets.size() + (fq != null ? ", far quay" : ""));
            }
        }
    }


    /**
     * CITY-8 haven (Wijnhaven / Leuvehaven type, user 11-03 "做你提出来的东西"): the block between two streets that run down to the
     * quay is dug out into a basin open to the water through the quay street (which crosses its mouth on a deck): the two streets
     * become the haven's quays, the houses across them face the water; a barge or two lie in it.
     */
    private final Map<String, Integer> havenWhy = new java.util.TreeMap<>();

    private void haven(int px, int pz, int ex, int ez, int[] near, int u0, int u1, int vq, int w) {
        if (p.mut(CityParams.MUT_NO_WATERFRONT)) return;
        int R = p.radius, len = 18;
        boolean big = !p.mut(CityParams.MUT_SMALL_PORT);
        // streets coming down to the quay (a carriageway cell just inland of the quay street's land-side pavement); the basin is
        // dug beside one of them, 14-20 wide
        List<int[]> arms = new ArrayList<>();               // {first, last} u of each street's carriageway there
        for (int u = u0; u <= u1; u++) {
            Integer k = plan.kinds.value(CityPlan.cell(cx + px * u + ex * (vq - w - 2), cz + pz * u + ez * (vq - w - 2)));
            if (k == null || k != 0) continue;
            if (!arms.isEmpty() && arms.get(arms.size() - 1)[1] >= u - 1) arms.get(arms.size() - 1)[1] = u;
            else arms.add(new int[]{u, u});
        }
        int[] best = null;
        double bestCost = Double.MAX_VALUE;
        // CITY-20 (user 11-04 "希望港口能更大一点"): a basin up to 28 wide and 26 long where the ground allows (it was 20 x 18)
        // CITY-46 (v51): up to 32 wide and 34 long (the blocks 4 wider; with the streets 4 wider the coast town's second haven had
        // no quay street to stand by)
        boolean wider = p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS);
        for (int tryLen : big ? (wider ? new int[]{34, 30, 26, 18} : new int[]{26, 18}) : new int[]{18}) {
        if (best != null) break;
        len = tryLen;
        for (int[] arm : arms)
            for (int side = -1; side <= 1; side += 2) {
                int edge = side > 0 ? arm[1] + p.pavement + 1 : arm[0] - p.pavement - 1;   // first cell beyond its pavement
                for (int width = big ? (wider ? 32 : 28) : 20; width >= 12; width -= 4) {
                    int ua = side > 0 ? edge : edge - width + 1, ub = side > 0 ? edge + width - 1 : edge;
                    if (ua < u0 + 2 || ub > u1 - 2) continue;
                    Integer lv = plan.street.get(CityPlan.cell(cx + px * ((ua + ub) / 2) + ex * vq, cz + pz * ((ua + ub) / 2) + ez * vq));
                    if (lv == null) continue;
                    boolean ok = true;
                    String why = "";
                    for (int u = ua; u <= ub && ok; u++)
                        for (int k = 0; k < len && ok; k++) {
                            int v = vq - w - 1 - k, x = cx + px * u + ex * v, z = cz + pz * u + ez * v;
                            long c = CityPlan.cell(x, z);
                            if (!inside(x, z) || t.wet(x, z) || taken.contains(c) || plan.street.containsKey(c) || Math.abs(g(x, z) - lv) > 6) { ok = false; why = !inside(x, z) ? "edge" : t.wet(x, z) ? "water" : plan.street.containsKey(c) ? "street" : taken.contains(c) ? "taken" : "slope"; }
                        }
                    if (!ok) { havenWhy.merge(why, 1, Integer::sum); continue; }
                    double cost = Math.abs((ua + ub) / 2.0) - width;
                    if (cost < bestCost) { bestCost = cost; best = new int[]{ua, ub, lv}; }
                    break;
                }
            }
        }
        if (best == null) { plan.log.add("haven: no room beside a street down to the quay (" + arms.size() + " streets; " + havenWhy + ")"); return; }
        int ua = best[0], ub = best[1], lev = best[2];
        int ws = sea - 1;                                  // the water surface of the sea / river (y 62 at sea level 63)
        for (int u = ua - 1; u <= ub + 1; u++)
            if (near[u + R] > 0) { int x = cx + px * u + ex * near[u + R], z = cz + pz * u + ez * near[u + R]; if (t.wet(x, z)) ws = t.water(x, z); }
        int floor = ws - 3;
        // the basin, from the end inland out to the open water (under the quay street and across the quay)
        int vEnd = vq - w - len, vOpen = Integer.MIN_VALUE;
        for (int u = ua; u <= ub; u++) vOpen = Math.max(vOpen, near[u + R]);
        for (int u = ua; u <= ub; u++)
            for (int v = vEnd; v < near[u + R]; v++) {
                int x = cx + px * u + ex * v, z = cz + pz * u + ez * v;
                long c = CityPlan.cell(x, z);
                if (t.wet(x, z)) continue;
                // CITY-46 (v51): the coastal battery stands at the haven's mouth (the main street 4 wider, its spot moved onto the
                // mouth and the dig took its cannon)
                if (p.version >= 51 && batteryCells.contains(c)) continue;
                // the quay street over the mouth; and any other carriageway crossing the basin, bridged at its own level (a random
                // world's haven walled one in, its coping a block over the street)
                boolean deck = plan.streetKind.containsKey(c) && (v >= vq - w && v <= vq + w || plan.kinds.value(c) == 0);
                boolean wall = u == ua || u == ub || v == vEnd;
                int top = deck ? plan.street.get(c) - 2 : Math.max(g(x, z), lev) + 6;
                for (int y = floor - 1; y <= top; y++) {
                    String id = y < floor ? "minecraft:stone_bricks" : y <= ws ? (wall ? "minecraft:mossy_stone_bricks" : "minecraft:water") : (wall && y <= lev ? "minecraft:stone_bricks" : CityPlan.AIR);
                    plan.set(x, y, z, id);
                }
                if (deck) { plan.set(x, plan.street.get(c) - 1, z, "minecraft:stone_bricks"); plan.bridge.add(c); continue; }
                if (wall) {                                       // the haven's quay wall, coping at the street's level
                    plan.set(x, lev, z, "minecraft:smooth_stone");
                    if (Math.floorMod(v, 6) == 0) plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall");
                    taken.add(c); h.put(c, lev); fixed.put(c, lev);
                    plan.quayCells.add(c);
                    continue;
                }
                plan.haven.add(c);
                taken.add(c);
                plan.quay.remove(c);
                removeStreet(c);
                plan.streetKind.remove(c);
            }
        // a barge moored along each side of the haven
        String along = Math.abs(ex) == 1 ? "x" : "z";
        for (int side = 0; side < (ub - ua >= 23 ? 3 : 2); side++) {      // a third in the middle of a wide basin
            int u = side == 0 ? ua + 1 : side == 1 ? ub - 5 : (ua + ub) / 2 - 2;
            for (int k = 0; k < 13; k++)
                for (int b = 0; b < 5; b++) {
                    int v = vEnd + 3 + k, x = cx + px * (u + b) + ex * v, z = cz + pz * (u + b) + ez * v;
                    if (!plan.haven.contains(CityPlan.cell(x, z))) continue;
                    boolean rim = b == 0 || b == 4 || k == 0 || k == 12;
                    plan.set(x, ws - 1, z, "minecraft:black_concrete");
                    plan.set(x, ws, z, rim ? "minecraft:black_concrete" : "minecraft:spruce_planks");
                    plan.set(x, ws + 1, z, rim ? "minecraft:red_concrete" : k >= 10 ? (b == 2 ? "minecraft:white_concrete" : "minecraft:glass_pane") : "minecraft:spruce_trapdoor[facing=north,half=bottom,open=false]");
                    if (!rim && k >= 10) { plan.set(x, ws + 2, z, b == 2 ? "minecraft:white_concrete" : "minecraft:glass_pane"); plan.set(x, ws + 3, z, "minecraft:dark_oak_slab[type=bottom]"); }
                }
            plan.barges++;
        }
        plan.log.add("haven " + (ub - ua + 1) + " x " + len + " at " + ua + ".." + ub);
    }

    /**
     * Dock cranes on the quay edge every 32 blocks (Rotterdam's electric quay cranes): an iron base, a tower, a jib out over the
     * water with a hook on a chain.
     */
    private void cranes(int px, int pz, int ex, int ez, int[] near, int u0, int u1, int vq, int w) {
        if (p.mut(CityParams.MUT_NO_WATERFRONT)) return;
        int R = p.radius;
        for (int u = u0 + 10; u <= u1 - 4; u += 32) {
            if (near[u + R] < 0) continue;
            int v = near[u + R] - 1, x = cx + px * u + ex * v, z = cz + pz * u + ez * v;
            long c = CityPlan.cell(x, z);
            if (!plan.quayCells.contains(c) || plan.haven.contains(c)) continue;
            Integer lev0 = plan.street.get(c);
            if (lev0 == null) continue;                          // CITY-24: a quay cell taken back since (as cranesAlong, CITY-21 §11)
            int lev = lev0;
            boolean clearJib = true;
            for (int k = -1; k <= 6; k++) {
                long jc = CityPlan.cell(x + ex * k, z + ez * k);
                Integer kind = plan.kinds.value(jc);
                if ((k > 0 && plan.harbour.contains(jc)) || (kind != null && kind != 1 && kind != 3)) clearJib = false;   // never over a carriageway
            }
            if (!clearJib) continue;
            craneAt(x, z, ex, ez, lev);
        }
    }

    /** A quay crane on the edge cell (x, z) at the quay's level, its jib out along (ex, ez). */
    private void craneAt(int x, int z, int ex, int ez, int lev) {
        {
            plan.set(x, lev + 1, z, "minecraft:iron_block");
            for (int y = lev + 2; y <= lev + 8; y++) plan.set(x, y, z, "minecraft:polished_blackstone_wall");
            plan.set(x, lev + 9, z, "minecraft:dark_oak_planks");
            plan.set(x - ex, lev + 9, z - ez, "minecraft:dark_oak_slab[type=bottom]");     // the cab's roof and counterweight behind
            plan.set(x - ex, lev + 8, z - ez, "minecraft:iron_block");
            for (int k = 1; k <= 6; k++) {
                int jx = x + ex * k, jz = z + ez * k;
                plan.set(jx, lev + 9, jz, "minecraft:dark_oak_fence");
                plan.harbour.add(CityPlan.cell(jx, jz));
            }
            int hx = x + ex * 6, hz = z + ez * 6;
            for (int y = lev + 4; y <= lev + 8; y++) plan.set(hx, y, hz, "minecraft:chain[axis=y]");
            plan.set(hx, lev + 3, hz, "minecraft:lantern[hanging=true]");
        }
    }

    /** On the sea front: a stone mole out into the water from the end of the quay with a red-and-white lighthouse on its head. */
    private void lighthouse(int px, int pz, int ex, int ez, int[] near, int u0, int u1, int vq, int w) {
        if (p.mut(CityParams.MUT_NO_WATERFRONT)) return;
        int R = p.radius;
        int[] tries = new int[32];
        for (int k = 0; k < 16; k++) { tries[2 * k] = u1 - 3 - 2 * k; tries[2 * k + 1] = u0 + 3 + 2 * k; }
        for (int u : tries) {
            if (u < u0 + 1 || u > u1 - 1 || near[u + R] < 0) continue;
            int v0 = near[u + R], lev = Integer.MIN_VALUE;
            Integer ql = plan.street.get(CityPlan.cell(cx + px * u + ex * (v0 - 1), cz + pz * u + ez * (v0 - 1)));
            if (ql == null) continue;
            lev = ql;
            int length = 18, ok = 0;
            for (int k = 0; k < length; k++) {
                int x = cx + px * u + ex * (v0 + k), z = cz + pz * u + ez * (v0 + k);
                boolean free = true;
                for (int l = -1; l <= 1; l++) {
                    int qx = x - pz * 0 + px * l, qz = z + pz * l;
                    long qc = CityPlan.cell(qx, qz);
                    // not across a bridge (its deck a street over the water; a random world's mole ran over one, a block above its carriageway)
                    if (!t.wet(qx, qz) || plan.harbour.contains(qc) || reserved.contains(qc) || plan.street.containsKey(qc) || spanLevel.containsKey(qc)) free = false;
                }
                if (!free || !inside(x, z)) break;
                ok++;
            }
            if (ok < 10) continue;
            for (int k = 0; k < ok; k++)
                for (int l = -1; l <= 1; l++) {
                    int x = cx + px * (u + l) + ex * (v0 + k), z = cz + pz * (u + l) + ez * (v0 + k);
                    if (!t.wet(x, z)) continue;
                    for (int y = t.ground(x, z) + 1; y < lev; y++) plan.set(x, y, z, y <= sea ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone");
                    plan.set(x, lev, z, "minecraft:smooth_stone");
                    if (l != 0 && k % 4 == 2) plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall");
                    plan.harbour.add(CityPlan.cell(x, z));
                }
            int lx = cx + px * u + ex * (v0 + ok - 1), lz = cz + pz * u + ez * (v0 + ok - 1);
            for (int y = lev + 1; y <= lev + 11; y++) plan.set(lx, y, lz, ((y - lev - 1) / 2) % 2 == 0 ? "minecraft:white_concrete" : "minecraft:red_concrete");
            plan.set(lx, lev + 12, lz, "minecraft:glass");
            plan.set(lx, lev + 13, lz, "minecraft:sea_lantern");
            plan.set(lx, lev + 14, lz, "minecraft:glass");
            plan.set(lx, lev + 15, lz, "minecraft:red_nether_brick_slab[type=bottom]");
            plan.lighthouses++;
            plan.log.add("lighthouse on a mole " + ok + " out at " + u);
            return;
        }
    }

    /**
     * A straight quay street along u from u0 to u1 at depth v (from the centre toward the water). Its level meets every street
     * that already crosses its line at that street's level and runs between them at most one block in four (the streets coming
     * down to the water end at all sorts of heights; a profile of its own ran into them and was clipped short); it stops before a
     * crossing it could not meet in grade. Laid outward both ways from the crossing nearest the middle; the first part, or null.
     */
    private CityPlan.Street quayStreet(int px, int pz, int ex, int ez, int u0, int u1, int v, int hw) {
        int n = u1 - u0 + 1;
        if (n < 12) return null;
        Integer[] anchor = new Integer[n];
        int mid = -1;
        for (int k = 0; k < n; k++) {
            int u = u0 + k;
            anchor[k] = plan.street.get(CityPlan.cell(cx + px * u + ex * v, cz + pz * u + ez * v));
            if (anchor[k] != null && (mid < 0 || Math.abs(k - n / 2) < Math.abs(mid - n / 2))) mid = k;
        }
        CityPlan.Street first = null;
        int[] ks = mid < 0 ? new int[]{0} : new int[]{mid, mid};
        int[] dirs = mid < 0 ? new int[]{1} : new int[]{-1, 1};
        for (int hv = 0; hv < dirs.length; hv++) {
            int dir = dirs[hv], k0 = ks[hv];
            List<double[]> pts = new ArrayList<>();
            List<Integer> lv = new ArrayList<>();
            double lev = anchor[k0] != null ? anchor[k0] : g(cx + px * (u0 + k0) + ex * v, cz + pz * (u0 + k0) + ez * v);
            int lastAnchorK = k0;
            double lastAnchorLev = lev;
            int stop = -1;
            for (int k = k0; k >= 0 && k < n; k += dir) {
                int u = u0 + k;
                int x = cx + px * u + ex * v, z = cz + pz * u + ez * v;
                if (!inside(x, z) || wet(x, z)) { stop = k; break; }
                if (anchor[k] != null && k != k0) {
                    int dist = Math.abs(k - lastAnchorK);
                    if (Math.abs(anchor[k] - lastAnchorLev) > dist / 4.0) { stop = k; break; }   // cannot meet it in grade
                    // re-shape the stretch since the last crossing as a straight ramp between the two levels
                    for (int j = 1; j < dist; j++) lv.set(lv.size() - dist + j, (int) Math.round(lastAnchorLev + (anchor[k] - lastAnchorLev) * j / (double) dist));
                    lev = anchor[k];
                    lastAnchorK = k;
                    lastAnchorLev = lev;
                } else if (k != k0) {
                    double gr = g(x, z);
                    lev += Math.max(-0.25, Math.min(0.25, gr - lev));
                }
                pts.add(new double[]{x, z});
                lv.add((int) Math.round(lev));
            }
            if (stop >= 0) {                                       // end clear of the crossing it could not meet
                int keep = Math.max(0, pts.size() - (hw + p.pavement + 2));
                while (pts.size() > keep) { pts.remove(pts.size() - 1); lv.remove(lv.size() - 1); }
            }
            if (pts.size() < 12) continue;
            int[] levels = new int[lv.size()];
            for (int k = 0; k < levels.length; k++) levels[k] = lv.get(k);
            CityPlan.Street st = street(1, pts, levels, Double.NaN, 0);
            if (!lay(st, hw)) { plan.log.add("quay part from " + (u0 + k0) + " not laid (" + pts.size() + ")"); continue; }
            plan.log.add("quay part from " + (u0 + k0) + ": " + plan.streets.get(plan.streets.size() - 1).n() + " of " + pts.size());
            if (first == null) first = plan.streets.get(plan.streets.size() - 1);
        }
        return first;
    }

    /**
     * The quay between a quay street (at depth vq) and the water's edge (shore[u]): paved at the street's level, a stone quay wall
     * down to the water, iron bollards along the edge, lime trees in a row (two where it is wide), lamps. side +1: the water lies
     * beyond the street (near bank), -1: before it (far bank).
     */
    private void apron(CityPlan.Street q, int px, int pz, int ex, int ez, int[] shore, int u0, int u1, int vq, int w, int side) {
        int R = p.radius;
        for (int u = u0; u <= u1; u++) {
            int sv = shore[u + R];
            if (sv < 0) continue;
            int cxq = cx + px * u + ex * vq, czq = cz + pz * u + ez * vq;
            Integer lev = plan.street.get(CityPlan.cell(cxq, czq));
            if (lev == null) continue;
            int from = side > 0 ? vq + w + 1 : sv, to = side > 0 ? sv - 1 : vq - w - 1;
            int width = to - from + 1;
            // row by row out from the street's pavement, each cell at the level of the one before it (all joined to the street)
            Integer prevLev = plan.street.get(CityPlan.cell(cx + px * u + ex * (vq + side * w), cz + pz * u + ez * (vq + side * w)));
            if (prevLev == null) continue;
            lev = prevLev;
            for (int step = 0; step < width; step++) {
                int v = side > 0 ? from + step : to - step;
                int x = cx + px * u + ex * v, z = cz + pz * u + ez * v;
                long c = CityPlan.cell(x, z);
                if (plan.street.containsKey(c) || taken.contains(c) || !inside(x, z) || water(x, z)) break;
                int ground = g(x, z);
                if (Math.abs(ground - lev) > 4) break;
                boolean edge = side > 0 ? v == to : v == from;
                for (int y = Math.min(ground, lev) - (edge ? 3 : 0); y < lev; y++) if (y > ground - (edge ? 4 : 1)) plan.set(x, y, z, edge ? (y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks") : "minecraft:dirt");
                int row0 = side > 0 ? v - from : to - v;
                boolean green = !edge && row0 >= 5;              // a wide quay (the shore bends away): a waterfront green beyond 5 rows
                plan.set(x, lev, z, edge ? "minecraft:smooth_stone" : green ? "minecraft:grass_block[snowy=false]" : pick(x, z, "minecraft:cobblestone", "minecraft:andesite", "minecraft:cobblestone", "minecraft:stone_bricks"));
                for (int y = lev + 1; y <= Math.max(ground, lev) + 5; y++) plan.set(x, y, z, CityPlan.AIR);
                putStreet(c, lev);
                plan.kinds.putValue(c, 1);
                plan.quayCells.add(c);
                h.put(c, lev); fixed.put(c, lev); taken.add(c);
                int k = Math.floorMod(u, 14);
                if (edge && k % 7 == 3) plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall");          // mooring bollard
                else if (edge && k == 10) { plan.set(x, lev + 1, z, "minecraft:polished_blackstone_wall"); plan.set(x, lev + 2, z, "minecraft:polished_blackstone_wall"); plan.set(x, lev + 3, z, "minecraft:lantern[hanging=false]"); }
                int row = side > 0 ? v - from : to - v;      // rows counted from the street side
                if (width >= 4 && k == 0 && (row == 1 || (width >= 8 && row == 4))) tree(x, lev + 1, z);
                else if (green && Math.floorMod(u, 7) == 3 && row % 5 == 2) tree(x, lev + 1, z);
                else if (green && Math.floorMod(u * 31 + v * 17, 11) == 0) plan.set(x, lev + 1, z, pick(x, z, "minecraft:flowering_azalea", "minecraft:red_tulip", "minecraft:white_tulip", "minecraft:azalea"));
                if (width >= 4 && k == 7 && row == 1) plan.set(x, lev + 1, z, "minecraft:spruce_stairs[facing=" + compass(-ex * side, -ez * side) + ",half=bottom]");
            }
        }
    }

    /**
     * Inland barges (Rhine barges, black hulls with a red sheer line, hatch covers, a white wheelhouse aft with its stovepipe and
     * a flag) moored along the quay; on a river only where at least 12 blocks of water stay open beside them.
     */
    private void barges(int px, int pz, int ex, int ez, int[] near, int[] far, int u0, int u1, boolean river) {
        int R = p.radius, len = 15, beam = 5;
        for (int ua = u0 + 4; ua + len < u1 - 2; ua += len + 12) {
            int v0 = Integer.MIN_VALUE;
            for (int u = ua; u < ua + len; u++) v0 = Math.max(v0, near[u + R]);
            if (v0 < 0) continue;
            v0 += 1;                                          // one block off the quay wall
            boolean ok = true;
            for (int u = ua; u < ua + len && ok; u++) {
                if (river && (far[u + R] < 0 || far[u + R] - v0 - beam < 8)) ok = false;
                for (int b = 0; b < beam && ok; b++) {
                    int x = cx + px * u + ex * (v0 + b), z = cz + pz * u + ez * (v0 + b);
                    long bc = CityPlan.cell(x, z);
                    if (!inside(x, z) || !water(x, z) || reserved.contains(bc) || plan.harbour.contains(bc) || spanLevel.containsKey(bc) || plan.street.containsKey(bc) || t.water(x, z) - t.ground(x, z) < 2) ok = false;   // never under a bridge
                }
            }
            if (!ok) continue;
            int ws = Integer.MIN_VALUE;
            for (int u = ua; u < ua + len; u++) for (int b = 0; b < beam; b++) ws = Math.max(ws, t.water(cx + px * u + ex * (v0 + b), cz + pz * u + ez * (v0 + b)));   // the real surface (y 62 in game)
            String along = Math.abs(px) == 1 ? "x" : "z";
            for (int k = 0; k < len; k++) {
                int u = ua + k;
                boolean bow = k < 2, stern = k >= len - 4;
                for (int b = 0; b < beam; b++) {
                    if (bow && (b == 0 || b == beam - 1)) continue;                 // a blunt, narrower bow
                    int x = cx + px * u + ex * (v0 + b), z = cz + pz * u + ez * (v0 + b);
                    boolean rim = b == 0 || b == beam - 1 || k == 0 || k == len - 1 || (bow && (b == 1 || b == beam - 2));
                    plan.set(x, ws - 1, z, "minecraft:black_concrete");
                    plan.set(x, ws, z, rim ? "minecraft:black_concrete" : "minecraft:spruce_planks");
                    plan.set(x, ws + 1, z, rim ? "minecraft:red_concrete" : stern ? "minecraft:air" : "minecraft:spruce_trapdoor[facing=north,half=bottom,open=false]");
                    if (stern && !rim && k >= len - 3) {
                        for (int y = ws + 1; y <= ws + 2; y++) plan.set(x, y, z, b == 2 ? "minecraft:white_concrete" : "minecraft:glass_pane");
                        plan.set(x, ws + 3, z, "minecraft:dark_oak_slab[type=bottom]");
                    }
                    plan.harbour.add(CityPlan.cell(x, z));
                }
            }
            int sx = cx + px * (ua + len - 3) + ex * (v0 + 2), sz = cz + pz * (ua + len - 3) + ez * (v0 + 2);
            plan.set(sx, ws + 4, sz, "minecraft:polished_blackstone_wall");
            int fx = cx + px * (ua + len - 1) + ex * (v0 + 2), fz = cz + pz * (ua + len - 1) + ez * (v0 + 2);
            plan.set(fx, ws + 2, fz, "minecraft:dark_oak_fence");
            plan.set(fx, ws + 3, fz, "minecraft:dark_oak_fence");
            plan.set(fx, ws + 4, fz, "minecraft:red_wall_banner[facing=" + compass(px, pz) + "]");
            plan.barges++;
        }
    }

    /** {u, landing v}: where a bridge crosses (nearest the centre, at a street that comes down to the quay if there is one). */
    private int[] bridgeSite(int px, int pz, int ex, int ez, int[] near, int[] far, int u0, int u1, int vq, int w) {
        int R = p.radius;
        int[] best = null;
        double bestCost = Double.MAX_VALUE;
        for (int u = u0 + w + 2; u <= u1 - w - 2; u++) {
            int landing = 0;
            boolean ok = true;
            for (int l = -w - 1; l <= w + 1 && ok; l++) {
                int f = far[u + l + R];
                if (f < 0 || near[u + l + R] < 0) ok = false;
                else landing = Math.max(landing, f + 2);
            }
            if (!ok) continue;
            int lx = cx + px * u + ex * (landing + 4), lz = cz + pz * u + ez * (landing + 4);
            if (!inside(lx, lz) || water(lx, lz)) continue;
            if (!airportZone.isEmpty())                          // CITY-21 §11: no bridge onto the airport's ground (water it filled reads as land)
                for (int v = vq; v <= landing + 4 && ok; v++)
                    for (int l = -w - 1; l <= w + 1 && ok; l++) ok = !airportZone.contains(CityPlan.cell(cx + px * (u + l) + ex * v, cz + pz * (u + l) + ez * v));
            if (!ok) continue;
            boolean street = plan.street.containsKey(CityPlan.cell(cx + px * u + ex * (vq - w - 2), cz + pz * u + ez * (vq - w - 2)));
            double cost = Math.abs(u) + (street ? 0 : 25) + (landing - vq) * 0.5;
            if (cost < bestCost) { bestCost = cost; best = new int[]{u, landing}; }
        }
        return best;
    }

    /** A quay bridge starts on existing paving. It can rise one step per two blocks from either end. */
    private int quayRise(int v, int v0, int landing) {
        return p.version < 55 ? 0 : Math.min(DECK - 1, Math.min(v - v0 + 2, landing - v + 1) / 2);
    }

    private boolean quayClear(int px, int pz, int ex, int ez, int u, int v0, int landing, int level, int w) {
        for (int v = v0; v <= landing; v++)
            for (int l = -w - 1; l <= w + 1; l++) {
                int x = cx + px * (u + l) + ex * v, z = cz + pz * (u + l) + ez * v;
                if (t.channel(x, z) && level + quayRise(v, v0, landing) < t.water(x, z) + 2) return false;
            }
        return true;
    }

    /**
     * A stone bridge (Regentessebrug type) from depth v0 to the landing on the far bank: the street's width at the quay's level, a
     * deck on stone piers every 8 blocks with arches between them, parapets with lamps; the water under it stays open.
     */
    private void bridge(int px, int pz, int ex, int ez, int u, int v0, int landing, int base, int hw) {
        int w = hw + p.pavement;
        int firstWet = -1;
        for (int v = v0; v <= landing; v++) {
            int lev = base + quayRise(v, v0, landing);
            boolean anyWet = false;
            for (int l = -w - 1; l <= w + 1; l++) {
                int x = cx + px * (u + l) + ex * v, z = cz + pz * (u + l) + ez * v;
                long c = CityPlan.cell(x, z);
                boolean wet = water(x, z);
                anyWet |= wet;
                if (Math.abs(l) == w + 1) {                       // parapet
                    if (plan.street.containsKey(c)) continue;
                    plan.set(x, lev, z, "minecraft:stone_bricks");
                    plan.set(x, lev + 1, z, Math.floorMod(v - v0, 8) == 4 ? "minecraft:stone_bricks" : "minecraft:stone_brick_wall");
                    if (Math.floorMod(v - v0, 8) == 4) plan.set(x, lev + 2, z, "minecraft:lantern[hanging=false]");
                    if (!wet) {
                        // CITY-27: a parapet on the water's edge is the bank's wall too: down into the water, an embankment
                        int ws = Integer.MIN_VALUE;
                        for (int[] e : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (water(x + e[0], z + e[1])) ws = Math.max(ws, t.water(x + e[0], z + e[1]));
                        for (int y = ws == Integer.MIN_VALUE ? g(x, z) + 1 : Math.min(g(x, z) + 1, ws - 2); y < lev; y++) plan.set(x, y, z, ws != Integer.MIN_VALUE && y <= ws + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                        if (ws != Integer.MIN_VALUE) plan.embankment.add(c);
                        taken.add(c); h.put(c, lev); fixed.put(c, lev);
                    }
                    else plan.harbour.add(c);
                    continue;
                }
                if (plan.street.containsKey(c) && !plan.quayCells.contains(c)) continue;
                int kind = Math.abs(l) <= hw ? 0 : 1;
                plan.set(x, lev, z, kind == 0 ? pick(x, z, "minecraft:stone_bricks", "minecraft:andesite") : "minecraft:polished_andesite");
                for (int y = lev + 1; y <= lev + 6; y++) plan.set(x, y, z, CityPlan.AIR);
                if (wet) {
                    plan.set(x, lev - 1, z, "minecraft:stone_bricks");
                    plan.bridge.add(c);
                    plan.harbour.add(c);
                } else {
                    for (int y = g(x, z) + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                }
                putStreet(c, lev);
                plan.kinds.putValue(c, kind);
                h.put(c, lev); fixed.put(c, lev); taken.add(c);
            }
            if (anyWet && firstWet < 0) firstWet = v;
        }
        // piers every 8 across the water (two thick), arches springing from them
        if (firstWet < 0) return;
        for (int v = firstWet + 4; v < landing - 2; v += 8)
            for (int l = -w - 1; l <= w + 1; l++)
                for (int dv = 0; dv < 2; dv++) {
                    int x = cx + px * (u + l) + ex * (v + dv), z = cz + pz * (u + l) + ez * (v + dv);
                    if (!water(x, z) || t.channel(x, z)) continue;
                    int lev = base + quayRise(v + dv, v0, landing);
                    for (int y = t.ground(x, z) + 1; y < lev - 1; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                    int ax = cx + px * (u + l) + ex * (v + (dv == 0 ? -1 : 2)), az = cz + pz * (u + l) + ez * (v + (dv == 0 ? -1 : 2));
                    if (water(ax, az) && !t.channel(ax, az)) { plan.set(ax, lev - 2, az, "minecraft:stone_brick_stairs[facing=" + compass(ex * (dv == 0 ? 1 : -1), ez * (dv == 0 ? 1 : -1)) + ",half=top]"); plan.harbour.add(CityPlan.cell(ax, az)); }
                }
    }

    /** Lots along both sides of a street: a house facing the street, its door on the pavement, where the ground allows. */
    private void lots(CityPlan.Street st, int hw, boolean main, int centre, boolean harbour) {
        lots(st, hw, main, centre, harbour, false);
    }

    /** Lots now laid along the naval base's own street (CITY-19). */
    private boolean navyStreet;
    /** CITY-19: the base's buildings still to place in its district, the designs placed so far, the district's reach from the base. */
    private int navyLeft = 6;
    private final Set<String> navyUsed = new HashSet<>();
    static final int NAVY_REACH = 100;

    /** A base building, one of the designs not yet standing in the district if there is one. */
    private String navyPick() {
        List<CityTemplates.Template> ts = CityTemplates.kind("navy");
        if (ts.isEmpty()) return null;
        List<CityTemplates.Template> fresh = new ArrayList<>();
        for (CityTemplates.Template t : ts) if (!navyUsed.contains(t.name)) fresh.add(t);
        List<CityTemplates.Template> from = fresh.isEmpty() ? ts : fresh;
        CityTemplates.Template t = from.get(rng.nextInt(from.size()));
        return "rt:" + t.index + ":" + t.name;
    }

    /**
     * CITY-19 (user 11-04 "参考二战珍珠港再来点建筑和设施"): the naval base's street is lined with the base's own buildings after
     * Pearl Harbor in 1941 (control tower, seaplane hangars, escape training tower, fuel tanks, barracks, the hammerhead crane);
     * every other street picks as before.
     */
    private CityDistricts districts;

    // Sample behind the pavement so opposite frontages can belong to different blocks.
    private District neighbourhood(CityPlan.Street st, int i, int side, boolean harbour) {
        if (p.version < 53 || navyStreet || p.mut(CityParams.MUT_MONOTONE)) return null;
        if (districts != null) {
            int x = (int)Math.round(st.x[i] - side * 15 * st.dz[i]);
            int z = (int)Math.round(st.z[i] + side * 15 * st.dx[i]);
            District d = districts.at(x, z, harbour);
            return plan.region == null ? d : plan.region.quarter(d, x - cx, z - cz);
        }
        if (harbour) return District.QUAY;
        int x = (int)Math.round(st.x[i] - side * 18 * st.dz[i]);
        int z = (int)Math.round(st.z[i] + side * 18 * st.dx[i]);
        if (station != null && Math.hypot(x - station.x(CityStation.MID, 0), z - station.z(CityStation.MID, 0)) < 76)
            return District.STATION;
        double r = Math.hypot(x - cx, z - cz) / p.radius;
        if (r < .27) return District.CENTRE;
        long tile = CitySites.mix(seed, Math.floorDiv(x - cx, 94), Math.floorDiv(z - cz, 94));
        if (r > .74 + ((tile >>> 12) & 15) * .009) return District.GARDEN;
        return (tile & 1) == 0 ? District.OLD : District.MODERN;
    }

    private String pickHouse(District district, boolean main, boolean nearCentre, boolean byPlaza, boolean harbour) {
        if (district != null && !byPlaza) {
            int n = rng.nextInt(100);
            // The legacy "branch" pool also contains 33-block flats. Select by actual
            // model for a low skyline at the forest and wider, flat roofs in new blocks.
            String model = switch (district) {
                case GARDEN -> n < 54 ? "kiefhoek" : null;
                case MODERN -> n < 46 ? "flats" : null;
                case STATION -> n < 12 ? "hotel" : null;
                case QUAY -> n < 44 ? "warehouse" : null;
                case WORKS -> n < 48 ? "warehouse" : null;
                case WORKERS -> n < 62 ? "kiefhoek" : null;
                case BANK -> n < 34 ? "merchant" : null;
                default -> null;
            };
            if (model != null) {
                var choices = CityTemplates.kind(district == District.GARDEN || district == District.MODERN || district == District.WORKERS ? "branch" : "harbour");
                if (districts != null) {
                    CityTemplates.Template chosen = CityDistricts.model(choices, model, rng);
                    if (chosen != null) return CityHouses.type(chosen);
                } else {
                    int start = rng.nextInt(choices.size());
                    for (int k = 0; k < choices.size(); k++) {
                        var t = choices.get((start + k) % choices.size());
                        if (t.name.startsWith(model)) return CityHouses.type(t);
                    }
                }
            }
            String kind = switch (district) {
                case QUAY -> n < 68 ? "harbour" : n < 85 ? "industry" : "main";
                case STATION -> n < 77 ? "main" : "cliff";
                case WORKS -> n < 64 ? "industry" : n < 86 ? "harbour" : "branch";
                case WORKERS -> n < 80 ? "branch" : "upper";
                case BANK -> n < 73 ? "main" : "upper";
                case CENTRE -> n < 37 ? "cliff" : "main";
                case OLD -> n < 68 ? "upper" : n < 88 ? "main" : "branch";
                case MODERN -> n < 71 ? "cliff" : n < 88 ? "main" : "upper";
                case GARDEN -> n < 82 ? "branch" : "upper";
            };
            String t = CityHouses.ofKind(rng, kind);
            if (t != null) return t;
        }
        if (navyStreet) {
            String t = navyPick();
            if (t != null) return t;
        }
        return CityHouses.pick(rng, main, nearCentre, byPlaza, harbour);
    }

    /**
     * CITY-7 (user 11-03 "不够像一个城市"): {@code infill} is the second pass over every street once all streets have their lots: the
     * gaps left in the street walls are filled with whatever fits (more picks, lots cut back to the building's own depth).
     */
    private void lots(CityPlan.Street st, int hw, boolean main, int centre, boolean harbour, boolean infill) {
        hw = half(st, hw);                                       // CITY-32: the main street's lots set back from its wider pavement
        boolean flexible = !p.mut(CityParams.MUT_NO_INFILL);
        navyStreet = st == navalStreet && naval && !p.mut(CityParams.MUT_NO_NAVY_YARD);
        // CITY-8 river towns: on a winding street a block along the compass takes more than one sample (a lot stepped by its
        // width in samples left gaps or ran into the one before), lots step back further, the ground in front of them paved (stoep)
        boolean along = riverTown || turned.contains(st);   // CITY-24: the diagonal avenues and the square's rim too
        for (int s = -1; s <= 1; s += 2) {
            lotSide = s;                                    // CITY-42: the department store's hand
            int i = 6;                                      // i: where the next lot's near edge starts along the street
            String prevType = null;                         // CITY-9: the template last placed on this side (not again next to it)
            Set<String> onStreet = usedOn.computeIfAbsent(st, k -> new HashSet<>());   // CITY-11: and not again along this street if another will do
            int attempts = 0;
            while (i < st.n() - 6) {
                if ((attempts++ & 15) == 0) CityPlan.checkpoint();
                // Short breaks in continuous frontage, including the second infill pass.
                if (p.version >= 53 && !main && !grand && !landmarksOnly && !navyStreet) {
                    District area = neighbourhood(st, i, s, harbour);
                    int period = area == District.GARDEN ? 40 : 88;
                    int gap = area == District.GARDEN ? 11 : area == District.QUAY ? 9 : area == District.MODERN ? 7
                            : area == District.BANK ? 16 : area == District.WORKS ? 13 : 0;
                    if (gap > 0 && Math.floorMod(i + 13 * s + (int)CitySites.mix(seed, (int)st.x[0], (int)st.z[0]), period) < gap) { i++; continue; }
                }
                // CITY-8 (user 11-03 "学习一下那种mc斜着线不同角度的房子怎么建"): where the street runs off the compass, a house turned to it
                if (landmarksOnly && landmark(st, i, main, harbour, centre, true) == null) { i += 2; continue; }
                if (along && !landmarksOnly && Math.min(Math.abs(st.dx[i]), Math.abs(st.dz[i])) > 0.17) {
                    int used = angledLot(st, i, s, hw, main, harbour, infill);
                    if (used > 0) { i += used; continue; }
                }
                District district = neighbourhood(st, i, s, harbour);
                boolean nearCentre = Math.hypot(st.x[i] - cx, st.z[i] - cz) < p.radius * 0.4;
                // CITY-6: the prototype's buildings are deeper (back yards) and wider; a lot that does not fit tries two others first
                String type = null;
                int w = 0, d = 0, ci = 0, facing = 0, backUsed = 0;
                boolean terrace = false, overflow = false;
                int[] rect = null;
                Integer out = null;
                List<Long> path = new ArrayList<>();
                double f0 = along ? Math.max(0.7, Math.max(Math.abs(st.dx[i]), Math.abs(st.dz[i]))) : 1;
                String forced = landmark(st, i, main, harbour, centre, infill);   // CITY-8: the infill pass tries the landmarks still missing too
                // CITY-46 (v51): a tram stop that does not fit here tries again a little further on (STOP_SHIFTS times 2) before a house
                // takes the ground (the bay's stop ran onto a widened side street's mouth, a house stood in its place: no stop, the
                // town a facade colour short). Not by leaving the sample empty and waiting: the coast's stop fits nowhere, its main
                // street stood empty over the stop's stretch and every house after it changed
                int stopShifts = forced != null && main && !infill && !landmarksOnly && p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) && forced.contains(":tram_stop") ? STOP_SHIFTS : 0;
                // CITY-46 (v51): where the naval base's building is due, every kind it has not built yet is tried (the picked one
                // first) before a house takes the ground: one random kind a sample left the coast town's base with two kinds or four
                // as the houses before it fell (CITY-19 asks three)
                List<String> navyTry = forced != null && !landmarksOnly && p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS) && "navy".equals(CityHouses.template(forced).kind) ? navyTries(forced) : null;
                int forcedTries = navyTry != null ? navyTry.size() : 1 + stopShifts;
                for (int attempt = 0; attempt < (landmarksOnly ? 1 : (infill || navyStreet ? 8 : 3) + (forced != null ? forcedTries : 0)) && rect == null; attempt++) {   // a landmark's try is extra; the base's buildings differ much in size
                boolean isForced = forced != null && attempt < forcedTries;
                type = isForced ? (navyTry != null ? navyTry.get(attempt) : forced) : pickHouse(district, main || grand, nearCentre, centre >= 0 && Math.abs(i - centre) < plazaReach() + 12, harbour);
                if (p.mut(CityParams.MUT_MONOTONE) && prevType != null && forced == null) type = prevType;
                else for (int re = 0; re < 3 && (type.equals(prevType) || onStreet.contains(type)) && !isForced; re++) type = pickHouse(district, main || grand, nearCentre, centre >= 0 && Math.abs(i - centre) < plazaReach() + 12, harbour);
                if (!isForced && forced == null && attempt == 0 && !infill && !main && !grand &&
                        (district == District.GARDEN || district == District.MODERN || district == District.STATION || district == District.BANK)) {
                    long key = CitySites.mix(seed ^ s, (int)st.x[i], (int)st.z[i]);
                    if (Math.floorMod(key, 100) < (district == District.GARDEN ? 14 : district == District.BANK ? 27 : 7)) {
                        String green = CityHouses.ofKind(rng, "park");
                        if (green != null && !green.equals(prevType)) type = green;
                    }
                }
                w = CityHouses.width(type);
                ci = i + (isForced && stopShifts > 0 ? 2 * attempt : 0) + (along ? (int) Math.round((w / 2) / f0) : w / 2);   // its centre: lots of different widths meet edge to edge
                if (ci >= st.n() - 6) { if (isForced && attempt > 0) continue; overflow = attempt == 0 && !infill; if (infill) continue; break; }
                double nx = -st.dz[ci] * s, nz = st.dx[ci] * s;
                facing = facing(nx, nz);
                double off = hw + p.pavement + 1;
                int px = (int) Math.round(st.x[ci] + nx * off), pz = (int) Math.round(st.z[ci] + nz * off);
                int full = CityHouses.depth(type), core = flexible ? CityHouses.core(type) : full;
                int deepest = backToBack(px, pz, nx, nz, full, core);   // CITY-46: half the block when a street runs behind it
                for (int dd = deepest; dd >= core && rect == null; dd = dd > core && dd - 3 < core ? core : dd - 3) {
                d = dd;
                int[] base = footprint(px, pz, facing, w, d);
                // the door opens onto the street. On a slanting street the compass-square lot clips the street: it steps back up to
                // three cells and a short front path (paved like the pavement, at its level) leads from the door to it (CITY-4)
                int[] toward = {0, 0};
                switch (facing) { case 0: toward[1] = -1; break; case 2: toward[1] = 1; break; case 3: toward[0] = -1; break; default: toward[0] = 1; }
                terrace = CityHouses.terrace(type) && !p.mut(CityParams.MUT_SPARSE);
                // river towns: a compass lot only flush with the pavement (a landmark may step back); where it would step back, a
                // turned house stands flush instead
                for (int back = 0; back <= (along ? (landmarksOnly ? 5 : 0) : 3) && rect == null; back++) {
                    int[] r = {base[0] - toward[0] * back, base[1] - toward[1] * back, base[2] - toward[0] * back, base[3] - toward[1] * back};
                    int[] front = CityHouses.door(type, r, facing, false);
                    path.clear();
                    Integer lev = null;
                    int fx = front[2], fz = front[3];
                    for (int k = 0; k <= back + 1 && lev == null; k++) {
                        lev = streetLevels.get(CityPlan.cell(fx, fz));
                        if (lev == null) { path.add(CityPlan.cell(fx, fz)); fx += toward[0]; fz += toward[1]; }
                    }
                    boolean univ = isForced && type.contains(":" + CityGrand.UNIVERMAG + ".");   // CITY-42: on its corner
                    if (univ && lev != null && !p.mut(CityParams.MUT_GRAND_NO_CORNER) && fits(r, facing, terrace) && !univermagCorner(r, facing, type)) { GRANDWHY.merge("univermag-corner", 1, Integer::sum); continue; }
                    String miss = lev == null ? "nolev" : !pathFree(path, lev) ? "path" : !fits(r, facing, terrace) ? "fits"
                            : !relief(r, lev) ? "relief" : frontOverWater(r, facing) ? "water" : null;
                    if (miss != null) {
                        if (grandHunt) GRANDWHY.merge(CityHouses.template(type).name.split("[.]")[0] + "-" + miss, 1, Integer::sum);
                        LOTWHY.merge("fits".equals(miss) ? (fitsWater(r) ? "fits-water" : "fits-lot") : miss, 1, Integer::sum);
                        if (isForced) LMWHY.merge(miss, 1, Integer::sum);
                        continue;
                    }
                    // CITY-44 (v49): the big buildings apart by their lots' own middles (grandFor measured from the street's sample:
                    // a deep lot's middle stands up to half its depth off it)
                    if (grandHunt && p.version >= 49 && !grandRoom(CityHouses.kindOf(type), (r[0] + r[2]) / 2.0, (r[1] + r[3]) / 2.0)) {
                        GRANDWHY.merge(CityHouses.template(type).name.split("[.]")[0] + "-apart", 1, Integer::sum);
                        continue;
                    }
                    rect = r;
                    out = lev;
                    backUsed = back;
                }
                }
                }
                if (overflow) break;
                if (rect == null && along && !landmarksOnly) {   // CITY-8: no compass lot fits here: a turned house might
                    int used = angledLot(st, i, s, hw, main, harbour, infill);
                    if (used > 0) { i += used; continue; }
                }
                if (rect != null) {
                    for (long c : path) pave(c, out);
                    if (along && backUsed > 0) stoep(rect, facing, backUsed, out);
                    int floor = out + 1;
                    foundation(rect, floor);
                    if (terrace) for (int x = rect[0]; x <= rect[2]; x++) for (int z = rect[1]; z <= rect[3]; z++) terraced.put(CityPlan.cell(x, z), facing);
                    if (forced == null && !harbour && !navyStreet && !(main || grand) && site(rect, facing)) {   // CITY-37: going up here
                        long hh = CitySites.mix(seed ^ 0x517EL, rect[0], rect[1]);
                        int roll = (int) Math.floorMod(hh >>> 20, 100);
                        int stage = roll < 20 ? CitySites.PIT : roll < 35 ? CitySites.PILES : roll < 75 ? CitySites.WALLS : CitySites.TOPPED;
                        CitySites.build(plan, rect, floor, facing, stage, Math.max(2, Math.min(4, (CityHouses.template(type).h - 2) / 4)), hh, houseColours(), p);
                        if (backUsed > 0 && p.version >= 51 && !p.mut(CityParams.MUT_NARROW_STREETS)) siteGatePath(plan.sites.get(plan.sites.size() - 1), out);
                    } else {
                    java.util.function.UnaryOperator<String> colours = houseColours();   // drawn once (its draws keep every later house as it was)
                    int height = CityHouses.build(plan, type, rect, floor, facing, rng, p.mut(CityParams.MUT_DOOR_BACK), p.mut(CityParams.MUT_NO_TURN), colours);
                    if (p.version >= 50 && !p.mut(CityParams.MUT_NO_LIGHTS))   // CITY-43: the template's lamps and fixes over it
                        CityHouses.patch(plan, type, rect, floor, facing, p.mut(CityParams.MUT_NO_TURN), colours);
                    int[] door = CityHouses.door(type, rect, facing, p.mut(CityParams.MUT_DOOR_BACK));
                    plan.houses.add(new CityPlan.House(type, rect, floor, facing, door[0], floor + door[4], door[1], door[2], door[3], height));
                    placed(type);
                    }
                    prevType = type;
                    onStreet.add(type);
                    // CITY-4 density: terraced houses (row, townhouse, shop) share their side walls, the rest keep a gap
                    double f1 = along ? Math.max(0.7, Math.max(Math.abs(st.dx[ci]), Math.abs(st.dz[ci]))) : 1;
                    i = ci + (along ? (int) Math.ceil((w - w / 2) / f1) : (w - w / 2)) + (terrace ? 0 : 1 + rng.nextInt(2));
                } else i += 2;
            }
        }
    }

    /**
     * CITY-46 (v51): the depth a lot fronting at (px, pz) and running back along (nx, nz) may take first: its full depth, or where
     * another street runs behind it nearer than two of them, half the ground between (its back yard cut, never the building: at
     * least its core). The streets 4 wider, a block between two streets 40 apart was 25 deep: the first street's lots took it all
     * with their yards and the far street had no house on that side (the plain town's street walls 60 % built, 68 % before).
     */
    private int backToBack(int px, int pz, double nx, double nz, int full, int core) {
        if (p.version < 51 || p.mut(CityParams.MUT_NARROW_STREETS) || full <= core) return full;
        for (int k = 1; k < 2 * full; k++)
            if (streetLevels.containsKey(CityPlan.cell((int) Math.round(px + nx * k), (int) Math.round(pz + nz * k)))) return Math.max(core, Math.min(full, k / 2));
        return full;
    }

    /**
     * CITY-46 (v51): a building site stepped back from its street: a path from its gate to the street (the lot's own path leads from
     * the template's door, another column: mc-coast's site gate opened onto a strip a yard's garden later took).
     */
    private void siteGatePath(CitySites.Site st, int lev) {
        int tx = st.facing == 1 ? 1 : st.facing == 3 ? -1 : 0, tz = st.facing == 0 ? -1 : st.facing == 2 ? 1 : 0;
        for (int u = st.gate; u <= st.gate + 1; u++) {
            List<Long> way = new ArrayList<>();
            int x = st.x(u, 0) + tx, z = st.z(u, 0) + tz;
            boolean met = false;
            for (int k = 0; k <= 3 && !met; k++, x += tx, z += tz) {
                long c = CityPlan.cell(x, z);
                if (streetLevels.containsKey(c)) met = true;
                else if (lots.contains(c) || taken.contains(c) || wet(x, z)) break;
                else way.add(c);
            }
            if (met) for (long c : way) pave(c, lev);
        }
    }

    /** CITY-46: the naval base's building picked (first), then every other kind it has not built yet, in their templates' order. */
    private List<String> navyTries(String picked) {
        List<String> out = new ArrayList<>();
        out.add(picked);
        for (CityTemplates.Template t : CityTemplates.kind("navy")) {
            String type = "rt:" + t.index + ":" + t.name;
            if (!navyUsed.contains(t.name) && !type.equals(picked)) out.add(type);
        }
        return out;
    }

    /** CITY-46: how many times a tram stop that did not fit tries again 2 further on before a house takes its sample. */
    static final int STOP_SHIFTS = 4;

    /** CITY-8 river towns: a pass of lots that places only the landmarks still missing. */
    private boolean landmarksOnly;
    /** CITY-17: that pass for the church alone, within this fraction of the radius (0: off). */
    private double huntR;

    /** Cells of the turned houses (CITY-8): they stand wall to wall with each other, a gap of one to the compass lots. */
    private final CityColumns angledLots = new CityColumns();

    // No pavement or lot changes until angledLot accepts a front. Reuse
    // column facts across its slides, pushbacks, width and depth retries.
    // Always check the full key. A collision only evicts the previous entry.
    private final long[] trialKey = new long[1024];
    private int lotAttempts;
    private final byte[] trialFlags = new byte[1024];
    private final int[] trialGround = new int[1024];
    private final String[] trialBlocker = new String[1024];
    private static int trialIndex(long key) {
        return (CityPlan.cellX(key) & 31) | ((CityPlan.cellZ(key) & 31) << 5);
    }

    private int trialFacts(long key) {
        int i = trialIndex(key);
        if (trialFlags[i] == 0 || trialKey[i] != key) {
            boolean road = streetLevels.containsKey(key);
            boolean side = (road && plan.kinds.value(key) != 0) || angledLots.contains(key);
            trialFlags[i] = (byte)(1 | (road ? 2 : 0) | (side ? 4 : 0));
            trialKey[i] = key;
        }
        return trialFlags[i];
    }

    private String trialClash(long key, int x, int z, int level) {
        int i = trialIndex(key);
        int flags = trialFacts(key);
        if ((flags & 8) == 0) {
            String reason = !inside(x, z) ? "edge" : lotWet(x, z) ? "wet" : lots.contains(key) ? "lot"
                    : taken.contains(key) ? ((flags & 2) != 0 ? "street" + plan.kinds.value(key) : "taken") : null;
            trialBlocker[i] = reason;
            if (reason == null) trialGround[i] = g(x, z);
            trialFlags[i] |= 8;
        }
        if (trialBlocker[i] != null) return trialBlocker[i];
        // The level and membership of neighbours in the candidate can change between retries.
        int gr = trialGround[i];
        return gr - level > p.maxCut - 1 || level - gr > p.maxFill - 1 ? "relief" : null;
    }

    // A 10 x 13 footprint projects to < 17 cells on either world axis. Try it
    // without boxing every column of every rejected slide. The index uses the
    // same 32 x 32 period as the per-front cache, so a single frame cannot alias.
    private final long[] trialCells = new long[32 * 32];
    private final byte[] trialTrim = new byte[32 * 32];
    private int trialCount;
    private final java.util.function.LongConsumer collectTrial = c -> trialCells[trialCount++] = c;

    // Preserve both insertion and removal order for accepted lots. The HashSet's
    // traversal breaks ties for the door, and later determines the write order.
    private Set<Long> trimmedLot(CityAngled.Frame f) {
        Set<Long> cells = f.cells();
        List<Long> trim = new ArrayList<>();
        for (Long c : cells) if (f.v(CityPlan.cellX(c), CityPlan.cellZ(c)) < 1.2 && streetLevels.containsKey(c)) trim.add(c);
        if (trim.size() <= f.w / 2 + 1) cells.removeAll(trim);
        List<Long> side = new ArrayList<>();
        for (Long c : cells) if ((trialFacts(c) & 4) != 0) side.add(c);
        if (!side.isEmpty() && side.size() <= cells.size() / 4) cells.removeAll(side);
        return cells;
    }

    private String trialReason(CityAngled.Frame f, long c, int level, int remove) {
        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
        String reason = trialClash(c, x, z, level);
        if (reason != null) return reason;
        for (int[] d : CityAngled.STEP) {
            int nx = x + d[0], nz = z + d[1];
            long m = CityPlan.cell(nx, nz);
            if (lots.contains(m) && (!f.in(nx, nz) || (trialTrim[trialIndex(m)] & remove) != 0)
                    && !angledLots.contains(m)) return "ring";
        }
        return null;
    }

    private double trialDepth(CityAngled.Frame f, int level, boolean last) {
        trialCount = 0;
        f.collect(collectTrial);
        // Front pavement may be trimmed first. Count side paving and turned
        // neighbours against the remaining area, never against the raw footprint.
        int front = 0, sides = 0, both = 0;
        for (int i = 0; i < trialCount; i++) {
            long c = trialCells[i];
            int mask = trialFacts(c) & 6;
            if ((mask & 2) != 0 && f.v(CityPlan.cellX(c), CityPlan.cellZ(c)) >= 1.2) mask &= ~2;
            trialTrim[trialIndex(c)] = (byte) mask;
            if ((mask & 2) != 0) front++;
            if ((mask & 4) != 0) sides++;
            if (mask == 6) both++;
        }
        int remove = front <= f.w / 2 + 1 ? 2 : 0;
        if (remove == 0 ? sides <= trialCount / 4 : sides - both <= (trialCount - front) / 4) remove |= 4;
        double clash = Double.MAX_VALUE;
        String first = null;
        boolean tied = false;
        for (int i = 0; i < trialCount; i++) {
            long c = trialCells[i];
            if ((trialTrim[trialIndex(c)] & remove) != 0) continue;
            double v = f.v(CityPlan.cellX(c), CityPlan.cellZ(c));
            if (v > clash) continue;
            String why = trialReason(f, c, level, remove);
            if (why == null) continue;
            if (v < clash) {
                clash = v;
                first = why;
                tied = false;
            } else if (!why.equals(first)) tied = true;
        }
        if (first != null && (last || clash < 7)) {
            // Only a tie between different reasons depends on HashSet order.
            if (tied) for (long c : trimmedLot(f)) {
                if (f.v(CityPlan.cellX(c), CityPlan.cellZ(c)) != clash) continue;
                String why = trialReason(f, c, level, remove);
                if (why != null) { first = why; break; }
            }
            LOTWHY.merge("angled-" + first, 1, Integer::sum);
        }
        return clash;
    }

    /**
     * A house turned to the street at sample i on side s (CityAngled): its front a block beyond the pavement, square to the street
     * there, 6-10 wide, 11-13 deep, pushed back up to two blocks to fit; the ground between it and the pavement paved (stoep); the
     * door on the front wall cell nearest its middle whose compass side toward the street is open. Returns the samples it used
     * along the street, 0 when none fits.
     */
    private int angledLot(CityPlan.Street st, int i, int s, int hw, boolean main, boolean harbour, boolean infill) {
        if ((++lotAttempts & 7) == 0) CityPlan.checkpoint();
        java.util.Arrays.fill(trialFlags, (byte)0);
        hw = half(st, hw);                                       // CITY-32
        int w = hw + p.pavement;
        // the second pass fits the gap: the run of open frontage from here (each sample's cell just beyond the pavement neither
        // built nor paved), a house as wide as it (4-10), then narrower
        int run = 0;
        if (infill)
            for (int k = i; k < st.n() - 6 && run < 10; k++) {
                long c = CityPlan.cell((int) Math.round(st.x[k] - st.dz[k] * s * (w + 1)), (int) Math.round(st.z[k] + st.dx[k] * s * (w + 1)));
                if (lots.contains(c) || streetLevels.containsKey(c)) break;
                run++;
            }
        boolean fit = infill && run >= 4;
        for (int attempt = 0; attempt < (infill ? 4 : 2); attempt++) {
            int width = fit ? switch (attempt) {
                case 0 -> run;
                case 1 -> run - 1;
                case 2 -> Math.max(4, run - 2);
                default -> 4;
            } : attempt >= 2 ? 5 + rng.nextInt(2) : (harbour ? 8 : main ? 7 : 6) + rng.nextInt(3);
            int depth = 11 + rng.nextInt(3);
            int ci = i + width / 2;
            if (ci >= st.n() - 6) return 0;
            double tl = Math.hypot(st.dx[ci], st.dz[ci]), tx = st.dx[ci] / tl, tz = st.dz[ci] / tl;
            double nx = -tz * s, nz = tx * s;                 // away from the street
            int facing = facing(nx, nz);
            int[] step = CityAngled.STEP[facing];             // from the house toward the street, along the compass
            Integer lev0 = streetLevels.get(CityPlan.cell((int) Math.round(st.x[ci] + nx * w), (int) Math.round(st.z[ci] + nz * w)));
            if (lev0 == null) lev0 = st.level[ci];
            for (int tryK = 0; tryK < 9; tryK++) {
                int push = tryK % 3, slide = tryK / 3;          // back from the pavement, then on along the street (a bend's inside)
                if (i + slide + width >= st.n() - 6) break;
                double front = w + 1.0 + push;
                // from the lot's near edge along the street (the next lot starts where this one ends: wall to wall on a straight)
                CityAngled.Frame f = new CityAngled.Frame(st.x[i + slide] + nx * front, st.z[i + slide] + nz * front, tx, tz, nx, nz, width, depth);
                double clash = trialDepth(f, lev0, false);
                if (clash < 7) continue;
                if (clash < Double.MAX_VALUE) {
                    f = new CityAngled.Frame(f.ox, f.oz, tx, tz, nx, nz, width, (int) Math.floor(clash) - 1);
                    if (trialDepth(f, lev0, true) < Double.MAX_VALUE) continue;
                }
                Set<Long> cells = trimmedLot(f);
                // the stoep: free ground between the pavement and the front (the strip before the house in its own frame, every
                // column of it: stepping back along a slanting normal skipped cells), flooded out from the street at its level
                Set<Long> fore = new HashSet<>();
                {
                    CityAngled.Frame band = new CityAngled.Frame(f.ox - nx * (push + 3) - tx, f.oz - nz * (push + 3) - tz, tx, tz, nx, nz, width + 2, push + 3);
                    for (long q : band.cells()) {
                        int qx = CityPlan.cellX(q), qz = CityPlan.cellZ(q);
                        if (cells.contains(q) || streetLevels.containsKey(q) || f.v(qx, qz) >= 0) continue;
                        if (!inside(qx, qz) || lotWet(qx, qz) || taken.contains(q) || lots.contains(q) || g(qx, qz) - lev0 > p.maxCut || lev0 - g(qx, qz) > p.maxFill) continue;
                        fore.add(q);
                    }
                }
                Set<Long> paved = new HashSet<>();
                ArrayDeque<Long> fq = new ArrayDeque<>();
                for (long q : fore) {
                    int x = CityPlan.cellX(q), z = CityPlan.cellZ(q);
                    for (int[] d : CityAngled.STEP) { Integer m = streetLevels.get(CityPlan.cell(x + d[0], z + d[1])); if (m != null && Math.abs(m - lev0) <= 1 && paved.add(q)) { fq.add(q); break; } }
                }
                while (!fq.isEmpty()) {
                    long q = fq.poll();
                    int x = CityPlan.cellX(q), z = CityPlan.cellZ(q);
                    for (int[] d : CityAngled.STEP) { long m = CityPlan.cell(x + d[0], z + d[1]); if (fore.contains(m) && paved.add(m)) fq.add(m); }
                }
                // the door: a front wall cell, its compass side toward the street open and on the street (or the stoep).
                // CITY-15 (user 11-03 screenshot: a door in a corner of a turned house, a way into the house beside it, the door
                // opening onto a wall): on a slanting front the wall steps, and the cell behind such a door was another wall cell
                // while the cell beside it was open; the door now stands in a straight piece of wall (the wall on both sides of it)
                // with a room behind it (an inside cell)
                long door = Long.MIN_VALUE;
                double best = Double.MAX_VALUE;
                int[] side = CityAngled.STEP[(facing + 1) % 4];
                for (long c : cells) {
                    int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                    long o = CityPlan.cell(x + step[0], z + step[1]);
                    if (f.v(x, z) > 1.6 || cells.contains(o)) continue;
                    Integer ol = streetLevels.get(o);
                    if ((ol == null || Math.abs(ol - lev0) > 1) && !paved.contains(o)) continue;
                    if (!p.mut(CityParams.MUT_CORNER_DOOR)) {
                        int ix = x - step[0], iz = z - step[1];
                        boolean room = cells.contains(CityPlan.cell(ix, iz));
                        for (int[] d : CityAngled.STEP) if (!cells.contains(CityPlan.cell(ix + d[0], iz + d[1]))) room = false;
                        if (!room || !cells.contains(CityPlan.cell(x + side[0], z + side[1])) || !cells.contains(CityPlan.cell(x - side[0], z - side[1]))) continue;
                    }
                    double dd = Math.abs(f.u(x, z) - width / 2.0);
                    if (dd < best && dd < width / 2.0 - 1) { best = dd; door = c; }
                }
                // CITY-40 (v46): a front at about 45 degrees is a staircase of corners - no cell of it stands in a straight piece of
                // wall, and the capital's four diagonal avenues out of its square had their street walls 17-57 % built, every turned
                // house along them refused for its door. The door gets a bay: of a front cell with a room behind it and the wall on
                // one side of it, the cell on the other side is taken into the house (free ground, the lot's relief), the wall straight
                // on both sides of the door
                if (door == Long.MIN_VALUE && p.version >= 46 && !p.mut(CityParams.MUT_CORNER_DOOR) && !p.mut(CityParams.MUT_NO_DOOR_BAY)) {
                    long bay = Long.MIN_VALUE;
                    for (long c : cells) {
                        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                        long o = CityPlan.cell(x + step[0], z + step[1]);
                        if (f.v(x, z) > 1.6 || cells.contains(o)) continue;
                        Integer ol = streetLevels.get(o);
                        if ((ol == null || Math.abs(ol - lev0) > 1) && !paved.contains(o)) continue;
                        int ix = x - step[0], iz = z - step[1];
                        boolean room = cells.contains(CityPlan.cell(ix, iz));
                        for (int[] d : CityAngled.STEP) if (!cells.contains(CityPlan.cell(ix + d[0], iz + d[1]))) room = false;
                        long a = CityPlan.cell(x + side[0], z + side[1]), b = CityPlan.cell(x - side[0], z - side[1]);
                        boolean ha = cells.contains(a), hb = cells.contains(b);
                        if (!room || ha == hb) continue;                // the wall on both sides already, or on neither
                        long add = ha ? b : a;
                        int ax = CityPlan.cellX(add), az = CityPlan.cellZ(add), gr = g(ax, az);
                        if (!inside(ax, az) || lotWet(ax, az) || streetLevels.containsKey(add) || lots.contains(add) || taken.contains(add)
                                || cells.contains(CityPlan.cell(ax + step[0], az + step[1])) || gr - lev0 > p.maxCut - 1 || lev0 - gr > p.maxFill - 1) continue;
                        double dd = Math.abs(f.u(x, z) - width / 2.0);
                        if (dd < best && dd < width / 2.0 - 1 || dd == best && door != Long.MIN_VALUE && c < door) { best = dd; door = c; bay = add; }
                    }
                    if (door != Long.MIN_VALUE) { cells.add(bay); paved.remove(bay); doorBays++; }
                }
                if (door == Long.MIN_VALUE) { LOTWHY.merge("angled-door", 1, Integer::sum); continue; }
                int[] rect=lotBounds(cells);
                if(blockedLot(rect)) continue;
                for (long q : paved) pave(q, lev0);
                int dx = CityPlan.cellX(door), dz = CityPlan.cellZ(door), ox = dx + step[0], oz = dz + step[1];
                Integer outLev = streetLevels.get(CityPlan.cell(ox, oz));
                int floor = (outLev != null ? outLev : lev0) + 1;
                // foundation: masonry under the walls down to the ground, earth inside, the ground above cut away
                for (long c : cells) {
                    int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), ground = g(x, z);
                    boolean edge = false;
                    for (int[] d : CityAngled.STEP) if (!cells.contains(CityPlan.cell(x + d[0], z + d[1]))) edge = true;
                    for (int y = ground + 1; y < floor - 1; y++) plan.set(x, y, z, edge ? "minecraft:stone_bricks" : "minecraft:dirt");
                    for (int y = floor; y <= Math.max(ground, floor) + 2; y++) plan.set(x, y, z, CityPlan.AIR);
                    h.put(c, floor - 1); fixed.put(c, floor - 1); taken.add(c); lots.intern(c); plan.lotsCells.add(c); angledLots.intern(c);
                }
                CityAngled.Design dz0 = design(width, st, ci, main, harbour, s);
                int height = CityAngled.build(plan, f, cells, floor, facing, dx, dz, dz0);
                if (!p.mut(CityParams.MUT_EMPTY_HOUSES)) CityInteriors.turned(plan, cells, floor, facing, dx, dz, dz0);   // CITY-15: stairs and rooms
                String type = "angled:" + dz0.name();
                plan.houses.add(new CityPlan.House(type, rect, floor, facing, dx, floor, dz, ox, oz, height, cells));
                return width + slide;
            }
        }
        return 0;
    }

    /** CITY-11: the templates already standing along each street. */
    private final Map<CityPlan.Street, Set<String>> usedOn = new HashMap<>();

    /** The last turned house's design on each street side (CITY-9: the next one differs). */
    private final Map<String, CityAngled.Design> lastDesign = new HashMap<>();

    /**
     * CITY-9 (user 11-03 "继续升级 提高要求 需要更多多样化"): a turned house's design by its district - the quay (warehouses,
     * merchant houses), the main street and the core (shops, merchant houses, tall gables), the inner ring (houses, 19th-century
     * flats), the outskirts (low houses, 1930s rows, villas) - in the town's palettes and favourite gable, never the same palette
     * and roof as the house before it on this side of the street.
     */
    private CityAngled.Design design(int width, CityPlan.Street st, int ci, boolean main, boolean harbour, int side) {
        if (p.mut(CityParams.MUT_MONOTONE)) return new CityAngled.Design("house", 0, CityAngled.STEPPED, CityAngled.HOME, 0, 3, 3, 0);
        double r = Math.hypot(st.x[ci] - cx, st.z[ci] - cz) / p.radius;
        String district = harbour ? "quay" : main || r < 0.35 ? "core" : r < 0.65 ? "inner" : "outer";
        District area = neighbourhood(st, ci, side, harbour);
        if (area != null) district = switch (area) {
            case QUAY, WORKS -> "quay";
            case WORKERS -> "workers";
            case BANK -> "bank";
            case CENTRE, STATION -> "core";
            case GARDEN -> "garden";
            case MODERN -> "modern";
            case OLD -> "inner";
        };
        String key = System.identityHashCode(st) + ":" + side;
        CityAngled.Design prev = lastDesign.get(key), out = null;
        for (int tries = 0; tries < 6; tries++) {
            out = pickDesign(width, district);
            if (prev == null || prev.palette != out.palette || prev.roof != out.roof) break;
        }
        lastDesign.put(key, out);
        return out;
    }

    private CityAngled.Design pickDesign(int width, String district) {
        double x = drng.nextDouble();
        String type;
        switch (district) {
            case "workers": type = "house"; break;
            case "bank": type = width >= 8 ? "merchant" : "shop"; break;
            case "garden": type = width >= 8 ? "villa" : x < .7 ? "house" : "modern"; break;
            case "modern": type = width >= 9 && x < .5 ? "flats" : "modern"; break;
            case "quay": type = width >= 9 ? "warehouse" : x < 0.6 ? "merchant" : "shop"; break;
            case "core": type = width >= 9 ? (x < 0.5 ? "flats" : "shop") : x < 0.45 ? "shop" : x < 0.8 ? "merchant" : "house"; break;
            case "inner": type = width >= 9 ? (x < 0.6 ? "flats" : x < 0.8 ? "villa" : "modern") : x < 0.55 ? "house" : x < 0.75 ? "merchant" : x < 0.9 ? "shop" : "modern"; break;
            default: type = width >= 9 ? (x < 0.4 ? "villa" : x < 0.8 ? "modern" : "flats") : x < 0.55 ? "house" : x < 0.85 || width < 7 ? "modern" : "villa";
        }
        int roof, ground, floors, bay = 2 + drng.nextInt(2), lintel = drng.nextInt(3), wood = drng.nextInt(3);
        int fav = drng.nextDouble() < 0.4 ? favRoof : drng.nextInt(4);           // stepped, spout, neck, bell: the town's favourite often
        switch (type) {
            case "merchant": roof = fav; ground = drng.nextDouble() < 0.25 ? CityAngled.LOADING : drng.nextBoolean() ? CityAngled.HOME : CityAngled.SHOP; floors = 3 + drng.nextInt(3); break;
            case "shop": roof = drng.nextDouble() < 0.7 ? fav : CityAngled.CORNICE; ground = CityAngled.SHOP; floors = 3 + drng.nextInt(2); break;
            case "house": roof = new int[]{fav, CityAngled.POINT, CityAngled.CORNICE, CityAngled.SPOUT}[drng.nextInt(4)]; ground = drng.nextBoolean() ? CityAngled.HOME : CityAngled.PORCH; floors = 2 + drng.nextInt(2); break;
            case "warehouse": roof = new int[]{CityAngled.POINT, CityAngled.HIPPED, CityAngled.CORNICE}[drng.nextInt(3)]; ground = CityAngled.LOADING; floors = 4 + drng.nextInt(2); bay = 2; lintel = 2 - drng.nextInt(2) * 2; break;
            case "flats": roof = drng.nextBoolean() ? CityAngled.CORNICE : CityAngled.MANSARD; ground = drng.nextBoolean() ? CityAngled.HOME : CityAngled.PORCH; floors = 3 + drng.nextInt(2); break;
            case "villa": roof = CityAngled.HIPPED; ground = CityAngled.PORCH; floors = 2; break;
            default: roof = CityAngled.FLAT; ground = drng.nextBoolean() ? CityAngled.HOME : CityAngled.PORCH; floors = 2 + drng.nextInt(2);
        }
        // palette: the town's first (45 %), second (25 %) or any; warehouses in brick, clinker or stone; the 1930s mostly white
        double y = drng.nextDouble();
        int palette = y < 0.45 ? palOrder[0] : y < 0.7 ? palOrder[1] : palOrder[2 + drng.nextInt(palOrder.length - 2)];
        if (type.equals("warehouse") && palette != 0 && palette != 5 && palette != 6) palette = new int[]{0, 5, 6}[drng.nextInt(3)];
        if (type.equals("modern")) palette = drng.nextDouble() < 0.6 ? 7 : new int[]{2, 3, 4}[drng.nextInt(3)];
        else if (palette == 7) palette = palOrder[0] == 7 ? 0 : palOrder[0];
        if (district.equals("garden") || district.equals("workers")) floors = 2;
        if (district.equals("bank")) floors = 3;
        if (district.equals("modern")) floors = 3 + drng.nextInt(2);
        return new CityAngled.Design(type, palette, roof, ground, lintel, bay, floors, wood);
    }

    /**
     * CITY-9 landmarks on round plans (any angle): 1 a tower mill on the outskirts (sails clear of the water, of every block
     * already standing at their height, and of the town's edge), 2 a water tower between the core and the outskirts. Beside a
     * street where the ground is free, its door on the street; before the houses (after them no frontage was left for it).
     */
    private final Map<String, Integer> SPWHY = new java.util.TreeMap<>();
    private final List<double[]> specials = new ArrayList<>();
    /** CITY-11: a market town's extra mills stand on the rim (the frontage within 4 of the edge is not the town's street wall). */
    private boolean edgeMills, towerAnywhere;

    /** The town tower where its kind wants it, else anywhere (a small town on cliffs had no room in the market band: no tower at all). */
    private boolean townTower(int hw) {
        if (placeSpecial(3, hw)) return true;
        towerAnywhere = true;
        boolean ok = placeSpecial(3, hw);
        towerAnywhere = false;
        return ok;
    }
    /** CITY-12: the town's designs (CityLandmarks.TOWERS, LIGHTS; CityAngled.MILLS, WATERS; the mills alternate first and second), its street and garden trees. */
    private int towerDesign, lightDesign, millFirst, millSecond, waterDesign, treeMain, treeSecond, millsBuilt;

    private boolean placeSpecial(int kind, int hw) {
        if (p.mut(CityParams.MUT_NO_LANDMARKS)) return false;
        // 1 windmill, 2 water tower, 3 town tower with spire, 4 lighthouse, 5 gasworks (CITY-11): footprint, door radius, where
        double rad = new double[]{0, 5.7, 4.7, 4.8, 4.8, 11.5, 8.25}[kind], body = new double[]{0, 4.6, 3.1, 4.4, 3.2, 7.3, 6.0}[kind];
        // CITY-12: its design (the same round site for each; the door's radius its own)
        int design = kind == 1 ? (millsBuilt % 2 == 0 ? millFirst : millSecond) : kind == 2 ? waterDesign : kind == 3 ? towerDesign : kind == 4 ? lightDesign : 0;
        if (kind == 1) body = CityAngled.millBody(design);
        else if (kind == 2) body = CityAngled.waterBody(design);
        else if (kind == 3) body = CityLandmarks.towerBody(design);
        else if (kind == 4) body = CityLandmarks.lightBody(design);
        double rMin = new double[]{0, edgeMills ? 0.82 : 0.7, 0.3, 0.0, 0.15, 0.4, 0.10}[kind], rMax = new double[]{0, 1.0, 0.65, 0.5, 1.0, 0.95, 0.78}[kind];   // mills out at the edge, where houses fit worst
        // a market town's tower between its inner and outer streets: in the plain grid's tight core blocks a round plan broke a
        // whole block's street wall (plain frontage 69% -> 65% in the core, 66% out here)
        if (kind == 3 && kind() == CityIdentity.MARKET) { rMin = 0.5; rMax = 0.75; }
        if (kind == 3 && towerAnywhere) { rMin = 0; rMax = 0.95; }   // a small town: anywhere off the main street
        double spacing = kind == 1 && kind() == CityIdentity.MARKET ? 22 : 40;   // a market town's mills stand in a group
        List<CityPlan.Street> order = new ArrayList<>(plan.streets);
        if (kind == 1 || kind == 5) java.util.Collections.reverse(order);   // the mill and the works out on the streets laid last (the outskirts)
        for (CityPlan.Street st : order)
            for (int i = 8; i < st.n() - 8; i += 3)
                for (int s = -1; s <= 1; s += 2) {
                    int w = half(st, hw) + p.pavement;                // CITY-32: beyond the main street's wider pavement
                    double r0 = Math.hypot(st.x[i] - cx, st.z[i] - cz) / p.radius;
                    if (r0 < rMin || r0 > rMax) continue;
                    double tl = Math.hypot(st.dx[i], st.dz[i]), nx = -st.dz[i] / tl * s, nz = st.dx[i] / tl * s;
                    double ccx = st.x[i] + nx * (w + 1.5 + rad), ccz = st.z[i] + nz * (w + 1.5 + rad);
                    // within the town: the body inside, a mill's sails (10.3 from its middle) within the town's limit (radius + 9)
                    if (Math.hypot(ccx - cx, ccz - cz) + (kind == 1 ? 10.3 : rad) > p.radius + (kind == 1 ? 9 : 4)) continue;
                    boolean apart = true;                               // landmarks spread over the town
                    for (double[] o : specials) if (Math.hypot(o[0] - ccx, o[1] - ccz) < spacing) apart = false;
                    if (!apart) continue;
                    if (kind == 4 && wd(ccx, ccz) > 35) continue;          // a lighthouse by the water
                    if (kind == 3 && st == plan.streets.get(0)) continue;   // the tower off the main street (its church, stops and park stay)
                    Integer lev = streetLevels.get(CityPlan.cell((int) Math.round(st.x[i] + nx * w), (int) Math.round(st.z[i] + nz * w)));
                    if (lev == null) continue;
                    Set<Long> cells = new HashSet<>();
                    boolean ok = true;
                    for (int x = (int) Math.floor(ccx - rad) - 1; x <= ccx + rad + 1 && ok; x++)
                        for (int z = (int) Math.floor(ccz - rad) - 1; z <= ccz + rad + 1 && ok; z++) {
                            if (Math.hypot(x + 0.5 - ccx, z + 0.5 - ccz) > rad) continue;
                            long c = CityPlan.cell(x, z);
                            int gr = g(x, z);
                            String why = !inside(x, z) ? "edge" : (p.version >= 55 ? lotWet(x, z) : wet(x, z)) ? "wet" : lots.contains(c) ? "lot" : streetLevels.containsKey(c) ? "street" : taken.contains(c) ? "taken" : gr - lev > p.maxCut - 1 || lev - gr > p.maxFill - 1 ? "relief" : null;
                            for (int[] d : CityAngled.STEP) if (why == null && lots.contains(CityPlan.cell(x + d[0], z + d[1]))) why = "ring";
                            if (why != null) { ok = false; SPWHY.merge(why, 1, Integer::sum); }
                            cells.add(c);
                        }
                    if (!ok) continue;
                    int facing = facing(nx, nz);
                    int[] step = CityAngled.STEP[facing];
                    int floor = lev + 1;
                    if (kind == 1) {                                   // the sails: over dry ground, nothing standing at their height
                        boolean clear = true;
                        int hy = floor + 16;
                        for (long c : CityAngled.sailCells(ccx, ccz, step[0], step[1])) {
                            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                            if (water(x, z) || !inside(x, z)) clear = false;
                            for (int y = hy - 9; y <= hy + 9 && clear; y++) { String b = plan.get(x, y, z); if (b != null && !CityPlan.AIR.equals(b) && !cells.contains(c)) clear = false; }
                        }
                        if (!clear) continue;
                    }
                    // the door on the body's side toward the street, a path from it to the pavement: both along the compass (CITY-26,
                    // in the game: beside a diagonal street a door set along the street's normal stood inside a square shaft, at
                    // its corner, and the path from it along the compass took out a column of the wall - a slot the tower's height)
                    int dx = (int) Math.floor(ccx + step[0] * (body - 0.5)), dz = (int) Math.floor(ccz + step[1] * (body - 0.5));
                    List<Long> path = new ArrayList<>();
                    int ox = dx + step[0], oz = dz + step[1];
                    Integer ol = null;
                    for (int k = 0; k < 8; k++) {
                        ol = streetLevels.get(CityPlan.cell(ox, oz));
                        if (ol != null) break;
                        long pc = CityPlan.cell(ox, oz);
                        if (!cells.contains(pc) && (taken.contains(pc) || lots.contains(pc) || wet(ox, oz))) break;
                        path.add(pc);
                        ox += step[0]; oz += step[1];
                    }
                    if (ol == null || Math.abs(ol - lev) > 1) continue;
                    for (long pc : path) cells.remove(pc);
                    int[] rect=lotBounds(cells);
                    if(blockedLot(rect)) continue;
                    for (long pc : path) pave(pc, lev);
                    // CITY-11: a paved forecourt between the pavement and the round body (a round plan meets the street at one point)
                    {
                        double tx = st.dx[i] / tl, tz = st.dz[i] / tl;
                        Set<Long> fore = new HashSet<>();
                        for (int x = (int) Math.floor(ccx - rad) - 2; x <= ccx + rad + 2; x++)
                            for (int z = (int) Math.floor(ccz - rad) - 2; z <= ccz + rad + 2; z++) {
                                long c = CityPlan.cell(x, z);
                                double lat = (x + 0.5 - st.x[i]) * nx + (z + 0.5 - st.z[i]) * nz, al = (x + 0.5 - st.x[i]) * tx + (z + 0.5 - st.z[i]) * tz;
                                if (cells.contains(c) || lat < w || lat > w + 1.5 + rad || Math.abs(al) > rad + 0.5) continue;
                                if (streetLevels.containsKey(c) || taken.contains(c) || lots.contains(c) || !inside(x, z) || wet(x, z) || Math.abs(g(x, z) - lev) > 3) continue;
                                fore.add(c);
                            }
                        Set<Long> paved = new HashSet<>();
                        ArrayDeque<Long> fq = new ArrayDeque<>();
                        for (long c : fore) { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); for (int[] d : CityAngled.STEP) { Integer m = streetLevels.get(CityPlan.cell(x + d[0], z + d[1])); if (m != null && Math.abs(m - lev) <= 1 && paved.add(c)) { fq.add(c); break; } } }
                        while (!fq.isEmpty()) { long c = fq.poll(); int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); for (int[] d : CityAngled.STEP) { long m = CityPlan.cell(x + d[0], z + d[1]); if (fore.contains(m) && paved.add(m)) fq.add(m); } }
                        for (long c : paved) pave(c, lev);
                    }
                    int outX = dx + step[0], outZ = dz + step[1];
                    for (long c : cells) {
                        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), ground = g(x, z);
                        for (int y = ground + 1; y < floor - 1; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                        for (int y = floor; y <= Math.max(ground, floor) + 2; y++) plan.set(x, y, z, CityPlan.AIR);
                        h.put(c, floor - 1); fixed.put(c, floor - 1); taken.add(c); lots.intern(c); plan.lotsCells.add(c);
                    }
                    String[] pal = CityAngled.PALETTES[palOrder[0] == 7 ? 0 : palOrder[0]];
                    String spireRoof = new String[]{"minecraft:deepslate_tiles", "minecraft:waxed_oxidized_copper", "minecraft:waxed_oxidized_copper", "minecraft:polished_blackstone_bricks"}[province];
                    int height;
                    switch (kind) {
                        case 1: height = CityAngled.mill(design, plan, cells, ccx, ccz, floor, facing, dx, dz, step[0], step[1]); millsBuilt++; break;
                        case 2: height = CityAngled.water(design, plan, cells, ccx, ccz, floor, facing, dx, dz); break;
                        case 3: height = CityLandmarks.tower(design, plan, cells, ccx, ccz, floor, facing, dx, dz, pal[1], pal[3], design == CityLandmarks.ZADELDAK ? "minecraft:deepslate_tiles" : spireRoof); break;
                        case 6: height = CityCivic.build(plan, cells, ccx, ccz, floor, facing, dx, dz); break;
                        case 4: height = CityLandmarks.light(design, plan, cells, ccx, ccz, floor, facing, dx, dz); break;
                        default: height = CityLandmarks.gasworks(plan, cells, ccx, ccz, floor, facing, dx, dz, (int) Math.round(st.dx[i] / tl * 9), (int) Math.round(st.dz[i] / tl * 9));   // the chimney beside the holder, along the street
                    }
                    if (!p.mut(CityParams.MUT_EMPTY_HOUSES)) CityInteriors.doorway(plan, dx, floor, dz, facing);   // CITY-15: a round wall thick at the door
                    String name = new String[]{"", "windmill", "watertower", "spire", "lighthouse", "gasworks", "civic"}[kind]
                            + (kind == 1 ? "." + CityAngled.MILLS[design] : kind == 2 ? "." + CityAngled.WATERS[design] : kind == 3 ? "." + CityLandmarks.TOWERS[design] : kind == 4 ? "." + CityLandmarks.LIGHTS[design] : "");
                    plan.houses.add(new CityPlan.House("angled:" + name, rect, floor, facing, dx, floor, dz, outX, outZ, height, cells));
                    specials.add(new double[]{ccx, ccz});
                    plan.log.add(name + " at " + (int) (ccx - cx) + "," + (int) (ccz - cz) + " (" + height + " high)");
                    return true;
                }
        plan.log.add("no room for a " + new String[]{"", "windmill", "water tower", "town tower", "lighthouse", "gasworks", "civic"}[kind] + " " + SPWHY);
        return false;
    }

    private static int[] lotBounds(Set<Long> cells) {
        int[] r={Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MIN_VALUE,Integer.MIN_VALUE};
        for(long c:cells) {
            int x=CityPlan.cellX(c),z=CityPlan.cellZ(c);
            r[0]=Math.min(r[0],x); r[1]=Math.min(r[1],z);
            r[2]=Math.max(r[2],x); r[3]=Math.max(r[3],z);
        }
        return r;
    }

    private boolean blockedLot(int[] r) {
        if(p.version<57 || !p.trunkStreets) return false;
        for(int x=r[0];x<=r[2];x++) for(int z=r[1];z<=r[3];z++)
            if(t.blocked(x,z)) return true;
        return false;
    }

    /** Front direction of a lot whose outward normal from the street is (nx, nz): 0 N, 1 E, 2 S, 3 W (it looks back at the street). */
    static int facing(double nx, double nz) {
        if (Math.abs(nx) > Math.abs(nz)) return nx > 0 ? 3 : 1;
        return nz > 0 ? 0 : 2;
    }

    /** {x0, z0, x1, z1} of a w (along the street) by d building whose front edge centre is (px, pz). */
    static int[] footprint(int px, int pz, int facing, int w, int d) {
        switch (facing) {
            case 0: return new int[]{px - w / 2, pz, px - w / 2 + w - 1, pz + d - 1};
            case 2: return new int[]{px - w / 2, pz - d + 1, px - w / 2 + w - 1, pz};
            case 3: return new int[]{px, pz - w / 2, px + d - 1, pz - w / 2 + w - 1};
            default: return new int[]{px - d + 1, pz - w / 2, px, pz - w / 2 + w - 1};
        }
    }

    /** A front path's cells: inside, dry, nothing on them, ground near the pavement's level. */
    private boolean pathFree(List<Long> path, int lev) {
        for (long c : path) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!inside(x, z) || wet(x, z) || taken.contains(c) || lots.contains(c) || Math.abs(g(x, z) - lev) > 3) return false;
        }
        return true;
    }

    /** One cell of a front path: paved at the pavement's level, a pavement cell of the street network. */
    private void pave(long c, int lev) {
        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), ground = g(x, z);
        for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
        plan.set(x, lev, z, "minecraft:polished_andesite");
        for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
        putStreet(c, lev);
        plan.kinds.putValue(c, 1);
        h.put(c, lev);
        fixed.put(c, lev);
        taken.add(c);
    }

    /** Terraced lots (CITY-4) by cell: the facing of the terraced house standing there. */
    private final Map<Long, Integer> terraced = new HashMap<>();

    /** The lot is free; a gap of one to other houses, except a terraced house against another facing the same way (shared wall). */
    private boolean fits(int[] r, int facing, boolean terrace) {
        for (int x = r[0] - 1; x <= r[2] + 1; x++)
            for (int z = r[1] - 1; z <= r[3] + 1; z++) {
                long c = CityPlan.cell(x, z);
                boolean core = x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3];
                if (lots.contains(c) && (core || !terrace || !Integer.valueOf(facing).equals(terraced.get(c)))) return false;
                if (!core) continue;
                if (!inside(x, z) || lotWet(x, z)) return false;
                if (taken.contains(c) && !p.mut(CityParams.MUT_OVERLAP)) return false;
            }
        return true;
    }


    /** CITY-8: a lot whose front (sills, awnings, steps on the pavement) would stand on a bridge over the water. */
    private boolean frontOverWater(int[] r, int facing) {
        CityHouses.Local l = new CityHouses.Local(r, facing, 0);
        for (int u = 0; u < l.w; u++) {
            int x = l.x(u, -1), z = l.z(u, -1);
            if (t.wet(x, z) && !plan.ponds.contains(CityPlan.cell(x, z))) return true;
        }
        return false;
    }

    private boolean relief(int[] r, int out) {
        int floor = out;   // the floor block lies at the pavement's level
        for (int x = r[0]; x <= r[2]; x++)
            for (int z = r[1]; z <= r[3]; z++) {
                int ground = g(x, z);
                if (ground - floor > p.maxCut || floor - ground > p.maxFill) return false;
            }
        return true;
    }

    /** Prototype foundation: masonry faces down to the ground, earth inside, the ground above cut away; cells taken and fixed. */
    private void foundation(int[] r, int floor) {
        for (int x = r[0]; x <= r[2]; x++)
            for (int z = r[1]; z <= r[3]; z++) {
                long c = CityPlan.cell(x, z);
                int ground = g(x, z);
                boolean edge = x == r[0] || x == r[2] || z == r[1] || z == r[3];
                for (int y = ground + 1; y < floor - 1; y++) plan.set(x, y, z, edge ? "minecraft:stone_bricks" : "minecraft:dirt");
                for (int y = floor; y <= Math.max(ground, floor) + 2; y++) plan.set(x, y, z, CityPlan.AIR);
                h.put(c, floor - 1);
                fixed.put(c, floor - 1);
                taken.add(c);
                lots.intern(c);
                plan.lotsCells.add(c);
            }
    }

    // ------------------------------------------------------------------ ground round it, lamps

    /** One ordered map replaces three maps keyed by the same boxed column. Keep the
     * insertion sequence and initial capacity so fill/cut writes retain their order. */
    private static final class BlendCell {
        final long cell;
        final int distance;
        int low, high;

        BlendCell(long cell, int distance, int low, int high) {
            this.cell = cell;
            this.distance = distance;
            this.low = low;
            this.high = high;
        }
    }

    private static final int[][] BLEND_STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** Prototype blend: free cells near a structure pulled to 1:1 slopes; beyond blendFill / blendCut a retaining wall instead. */
    private void blend() {
        Map<Long, BlendCell> field = new HashMap<>();
        ArrayDeque<BlendCell> q = new ArrayDeque<>();
        // Adjacent columns share most neighbours. Packed x/z longs hash to x^z,
        // turning these probes into boxed tree walks. Keep the original map and
        // its iteration order, caching only exact hits on the mutable cells.
        // At most 65536 references, local to this pass. Entries are never removed.
        int side = fixed.size() < 4096 ? 64 : 256;
        BlendCell[] nearby = new BlendCell[side * side];
        // CITY-26: on graded ground the slopes run out until they meet it (gradeBlend), never a wall short of that: within 6 the
        // free ground was pulled to the street or lot and the hill beyond stood as it lay, its face open 20 and more high
        int radius = gradedGround ? Math.max(p.blendRadius, p.gradeBlend) : p.blendRadius;
        int fillMax = gradedGround ? Integer.MAX_VALUE : p.blendFill, cutMax = gradedGround ? Integer.MAX_VALUE : p.blendCut;
        int scanned = 0;
        for (Map.Entry<Long, Integer> e : fixed.entrySet()) {
            if ((scanned++ & 2047) == 0) CityPlan.checkpoint();
            BlendCell seed = new BlendCell(e.getKey(), 0, e.getValue(), e.getValue());
            field.put(e.getKey(), seed);
            nearby[(CityPlan.cellX(seed.cell) & (side - 1)) * side + (CityPlan.cellZ(seed.cell) & (side - 1))] = seed;
            q.add(seed);
        }
        while (!q.isEmpty()) {
            if ((scanned++ & 2047) == 0) CityPlan.checkpoint();
            BlendCell c = q.poll();
            if (c.distance >= radius) continue;
            int x = CityPlan.cellX(c.cell), z = CityPlan.cellZ(c.cell);
            for (int[] d : BLEND_STEPS) {
                int nx = x + d[0], nz = z + d[1];
                long n = CityPlan.cell(nx, nz);
                int slot = (nx & (side - 1)) * side + (nz & (side - 1));
                BlendCell next = nearby[slot];
                if (next == null || next.cell != n) next = field.get(n);
                if (next == null) {
                    if (!worked(nx, nz) || fortZone.contains(n)) continue;
                    next = new BlendCell(n, c.distance + 1, c.low - 1, c.high + 1);
                    field.put(n, next);
                    q.add(next);
                } else if (next.distance != 0) {
                    next.low = Math.max(next.low, c.low - 1);
                    next.high = Math.min(next.high, c.high + 1);
                }
                nearby[slot] = next;
            }
        }
        List<long[]> walls = new ArrayList<>();
        for (BlendCell column : field.values()) {
            if (column.distance == 0) continue;
            long c = column.cell;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (wet(x, z) || t.channel(x, z)) continue;   // even under an unused span
            // CITY-19 (user 11-04 "这土和草方块没清理掉"): nor the water a haven was dug for - the slope from its quay walls was
            // laid over the basin as earth and turf, hanging over the water
            if (plan.haven.contains(c) && !p.mut(CityParams.MUT_BLEND_HAVEN)) continue;
            int ground = g(x, z), lo = column.low, hi = column.high;
            if (ground < lo) {
                if (lo - ground > fillMax) { walls.add(new long[]{c, 1}); continue; }
                for (int y = ground + 1; y < lo; y++) plan.set(x, y, z, "minecraft:dirt");
                plan.set(x, lo, z, "minecraft:grass_block");
                if (p.version >= 42) plan.earthTurf.add(CityPlan.pack(x, lo, z));   // CITY-36: in the land's turf at the end
                if (!p.mut(CityParams.MUT_LEAVE_PLANTS)) clearPlants(plan, x, z, ground, lo);   // CITY-26: a tall plant's top over the fill
                h.put(c, lo);
                sloped.add(c);
            } else if (ground > hi) {
                if (ground - hi > cutMax) { walls.add(new long[]{c, 0}); continue; }
                for (int y = hi + 1; y <= ground; y++) plan.set(x, y, z, CityPlan.AIR);
                plan.set(x, hi, z, "minecraft:grass_block");
                if (p.version >= 42) plan.earthTurf.add(CityPlan.pack(x, hi, z));
                if (!p.mut(CityParams.MUT_LEAVE_PLANTS)) clearPlants(plan, x, z, hi, ground);   // CITY-26: the grass and flowers of the slope cut away
                h.put(c, hi);
                sloped.add(c);
            }
        }
        if (gradedGround) retaining();
        for (long[] wv : walls) {
            long c = wv[0];
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (field.get(c).distance != 1) continue;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Integer lev = fixed.get(CityPlan.cell(x + d[0], z + d[1]));
                if (lev == null) continue;
                if (wv[1] == 1) {        // fill side: a wall up to the structure's level with a railing on top
                    // CITY-27: on the water's edge (beside a great port's quay) the wall goes down into the water as an embankment's
                    int ws = Integer.MIN_VALUE;
                    for (int[] e : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (t.wet(x + e[0], z + e[1]) && !plan.ponds.contains(CityPlan.cell(x + e[0], z + e[1]))) ws = Math.max(ws, t.water(x + e[0], z + e[1]));
                    int from = ws == Integer.MIN_VALUE ? g(x, z) + 1 : Math.min(g(x, z) + 1, ws - 2);
                    for (int y = from; y <= lev; y++) plan.set(x, y, z, ws != Integer.MIN_VALUE && y <= ws + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                    plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
                    if (ws != Integer.MIN_VALUE) plan.embankment.add(c);
                    h.put(c, lev);
                } else {                 // cut side: the bank faced with masonry down to the structure's level
                    for (int y = lev + 1; y <= g(x, z); y++) plan.set(x, y, z, "minecraft:stone_bricks");
                }
                taken.add(c);
                break;
            }
        }
    }

    /**
     * CITY-26 (user 11-05 "和巴黎市区的塞纳河一样 城市和河流完美结合 如果是湖泊的话也就是围起来加上栏杆罢了"): the shores of the town's
     * water - river, lake, the sea beyond the harbour's works - walled and railed where nothing else stands on them
     * ({@link CityShores}), the promenade behind; the columns taken.
     */
    private void shores() {
        int r = p.radius;
        Set<Long> walk = new HashSet<>();
        CityShores.Ground gr = new CityShores.Ground() {
            @Override public int level(int x, int z) { return g(x, z); }
            @Override public boolean water(int x, int z) { long c = CityPlan.cell(x, z); return t.wet(x, z) && !plan.ponds.contains(c) && !spanDeck.contains(c) && !plan.bridge.contains(c); }
            @Override public int surface(int x, int z) { return t.water(x, z); }
            @Override public boolean free(int x, int z) {
                long c = CityPlan.cell(x, z);
                // CITY-35 (v41): ground set aside (the great port's shore) beyond the uneven edge stays unbuilt - walled as any shore
                boolean res = reserved.contains(c);
                if (res && (p.version < 41 || inside(x, z))) return false;
                if (Math.hypot(x - cx, z - cz) > r - 1 || (res ? t.wet(x, z) : wet(x, z)) || lots.contains(c)) return false;
                if ((fixed.containsKey(c) || taken.contains(c)) && !cornerPaved.contains(c)) return false;   // a corner's paving: walled on the water's side too
                if (streetLevels.containsKey(c) || plan.harbour.contains(c) || plan.quayCells.contains(c) || plan.haven.contains(c) || plan.bridge.contains(c) || plan.pier.contains(c)
                        || plan.navalPier.contains(c) || plan.moorings.contains(c) || plan.dock.contains(c) || plan.slipway.contains(c) || plan.breakwater.contains(c) || plan.monument.contains(c)) return false;
                int l = level(x, z);
                for (int y = l + 1; y <= l + 3; y++) { String b = plan.get(x, y, z); if (b != null && !CityPlan.AIR.equals(b)) return false; }   // something stands on it
                return true;
            }
            @Override public void set(int x, int z, int level) { long c = CityPlan.cell(x, z); h.put(c, level); taken.add(c); }
        };
        Set<Long> bank = CityShores.build(plan, gr, cx - r, cz - r, cx + r, cz + r, walk);
        plan.log.add("shores: " + bank.size() + " columns embanked and railed, promenade " + walk.size());
    }

    static final Set<String> EARTH = Set.of("minecraft:dirt", "minecraft:coarse_dirt", "minecraft:podzol", "minecraft:grass_block", "minecraft:farmland", "minecraft:rooted_dirt");
    static final Set<String> MASONRY = Set.of("minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:polished_andesite", "minecraft:andesite",
            "minecraft:cobblestone", "minecraft:stone", "minecraft:smooth_stone", "minecraft:bricks");

    private static String bare(String b) {
        int i = b.indexOf('[');
        return i < 0 ? b : b.substring(0, i);
    }

    /** CITY-26: the top of the ground in a free column as planned: its earth, masonry or paving standing on the ground below. */
    private int groundTop(int x, int z) {
        int g = g(x, z), top = g - 33;
        for (int y = g - 32; y <= g + 24; y++) {
            String b = plan.get(x, y, z);
            boolean ground = b == null ? y <= t.ground(x, z) || y <= g : EARTH.contains(bare(b)) || MASONRY.contains(bare(b));
            if (!ground) break;
            top = y;
        }
        return top;
    }

    private static final int[][] FACE_NEIGHBOURS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    // The sweep only revisits a column from the two adjacent rows. Remember
    // its first level even after facing the column, as the original map did.
    private int faceLevel(int[] top, int width, int x, int z) {
        int slot = (x - cx + p.radius + 1) % 3 * width + (z - cz + p.radius + 1);
        int value = top[slot];
        if (value != Integer.MIN_VALUE) return value;
        // Fixed cells can never be stepFree, so their saved level always wins.
        Integer level = fixed.get(CityPlan.cell(x, z));
        return top[slot] = level == null ? groundTop(x, z) : level;
    }

    /**
     * CITY-26: every step of 3 and more left between two free columns of the town (the slopes of two things built close together
     * that could not meet, a garden's beds, a cut round a corner) faced with masonry, whichever pass made it: no open earth face.
     * Returns the columns faced.
     */
    private int faceSteps() {
        int n = 0, r = p.radius;
        int width = 2 * r + 3;
        int[] top = new int[3 * width];
        java.util.Arrays.fill(top, Integer.MIN_VALUE);
        for (int x = cx - r; x <= cx + r; x++) {
            int ahead = (x - cx + r + 2) % 3 * width;
            java.util.Arrays.fill(top, ahead, ahead + width, Integer.MIN_VALUE);
            for (int z = cz - r; z <= cz + r; z++) {
                long c = CityPlan.cell(x, z);
                if (!stepFree(x, z, c)) continue;
                int tc = faceLevel(top, width, x, z);
                for (int[] d : FACE_NEIGHBOURS) {
                    int qx = x + d[0], qz = z + d[1];
                    long m = CityPlan.cell(qx, qz);
                    if (t.wet(qx, qz) && !plan.ponds.contains(m)) continue;
                    int tm = faceLevel(top, width, qx, qz);
                    if (tc - tm < 3) continue;                       // this column the higher one: its face
                    boolean faced = false;
                    for (int y = tm + 1; y < tc; y++) {
                        String b = plan.get(x, y, z);
                        if (b == null ? y > t.ground(x, z) && y > g(x, z) : !EARTH.contains(bare(b))) continue;
                        plan.set(x, y, z, y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                        faced = true;
                    }
                    if (faced) { n++; break; }
                }
            }
        }
        return n;
    }

    /** A column of the town no street, lot or work stands on (its ground is its own). */
    private boolean stepFree(int x, int z, long c) {
        return inside(x, z) && Math.hypot(x - cx, z - cz) <= p.radius && !streetLevels.containsKey(c) && !lots.contains(c) && !(t.wet(x, z) && !plan.ponds.contains(c)) && !fixed.containsKey(c)
                && !plan.harbour.contains(c) && !plan.quayCells.contains(c) && !plan.haven.contains(c) && !plan.naval.contains(c) && !plan.bridge.contains(c) && !plan.monument.contains(c) && !fortZone.contains(c)
                && !stationZone.contains(c) && !airportZone.contains(c);
    }

    /** CITY-26: the free cells {@link #blend} filled or cut. */
    private final Set<Long> sloped = new HashSet<>();

    /**
     * CITY-26: where the slopes from two things built close together at different heights cannot meet (a street and a lot below
     * it, two streets climbing apart), the step left between them - 3 or more - is faced with masonry, a retaining wall, not an
     * earth bank's open face. Returns the columns faced.
     */
    private int retaining() {
        int n = 0;
        Set<Long> done = new HashSet<>();
        for (long c : sloped) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            int tc = g(x, z);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int qx = x + d[0], qz = z + d[1];
                long m = CityPlan.cell(qx, qz);
                if (t.wet(qx, qz) || !inside(qx, qz)) continue;
                int tm = g(qx, qz);
                if (Math.abs(tm - tc) < 3) continue;
                long hiCell = tm > tc ? m : c;
                if (fixed.containsKey(hiCell)) continue;            // a street's or a lot's own face: faces()
                int hx = CityPlan.cellX(hiCell), hz = CityPlan.cellZ(hiCell), top = Math.max(tm, tc), low = Math.min(tm, tc);
                for (int y = low + 1; y < top; y++) {
                    String b = plan.get(hx, y, hz);
                    if (b != null && !b.equals("minecraft:dirt") && !b.startsWith("minecraft:grass_block")) continue;
                    plan.set(hx, y, hz, y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                }
                if (done.add(hiCell)) n++;
            }
        }
        plan.log.add("retaining walls " + n + " columns");
        return n;
    }

    /**
     * CITY-10 back gardens: the free ground behind the houses (within 7 of a lot, 3 or more from a street) laid out in plots of
     * 6 with hedges and fences between them; in them lawns with a tree, vegetable beds, flower beds, berry bushes, a shed, a
     * compost corner. Returns the columns planted.
     */
    private int gardens() {
        if (p.mut(CityParams.MUT_PLAIN_GROUNDS)) return 0;
        Map<Long, Integer> d = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        int scanned = 0;
        for (long c : lots.asSet(CityPlan.WORKER.get())) {
            if ((scanned++ & 2047) == 0) CityPlan.checkpoint();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] dd : ROAD_NEIGHBOURS) { long m = CityPlan.cell(x + dd[0], z + dd[1]); if (gardenFree(m) && !d.containsKey(m)) { d.put(m, 1); q.add(m); } }
        }
        while (!q.isEmpty()) {
            if ((scanned++ & 2047) == 0) CityPlan.checkpoint();
            long c = q.poll();
            if (d.get(c) >= 7) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] dd : ROAD_NEIGHBOURS) { long m = CityPlan.cell(x + dd[0], z + dd[1]); if (gardenFree(m) && !d.containsKey(m)) { d.put(m, d.get(c) + 1); q.add(m); } }
        }
        int planted = 0;
        String[] flowers = {"minecraft:red_tulip", "minecraft:orange_tulip", "minecraft:white_tulip", "minecraft:pink_tulip", "minecraft:cornflower", "minecraft:oxeye_daisy", "minecraft:poppy", "minecraft:dandelion"};
        String[] crops = {"minecraft:wheat[age=7]", "minecraft:carrots[age=7]", "minecraft:potatoes[age=7]", "minecraft:beetroots[age=3]"};
        for (long c : d.keySet()) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean nearStreet = false;
            for (int i = -2; i <= 2 && !nearStreet; i++) for (int j = -2; j <= 2 && !nearStreet; j++) if (streetLevels.containsKey(CityPlan.cell(x + i, z + j))) nearStreet = true;
            if (nearStreet) continue;
            int y = g(x, z), lx = Math.floorMod(x, 6), lz = Math.floorMod(z, 6);
            long hsh = (Math.floorDiv(x, 6) * 0x9E3779B97F4A7C15L) ^ (Math.floorDiv(z, 6) * 0xC2B2AE3D27D4EB4FL);
            hsh ^= hsh >>> 31;
            int kind = (int) Math.floorMod(hsh, 10);
            String top = null, ground = "minecraft:grass_block[snowy=false]";
            if (lx == 0 || lz == 0) top = Math.floorMod(hsh >>> 8, 3) == 0 ? "minecraft:spruce_fence" : "minecraft:azalea_leaves[distance=1,persistent=true]";
            else switch (kind) {
                case 0: case 1: if (lx == 3 && lz == 3) { tree(x, y + 1, z, treeSecond); planted++; } break;   // a lawn with a tree (the town's second kind)
                case 2: case 3: ground = "minecraft:farmland[moisture=7]"; top = crops[(int) Math.floorMod((hsh >>> 4) + lz, crops.length)]; break;   // vegetables in rows
                case 4: if ((lx + lz) % 2 == 0) top = flowers[(int) Math.floorMod(hsh + lx * 7 + lz * 3, flowers.length)]; break;
                case 5: if ((lx + lz) % 2 == 1) top = "minecraft:sweet_berry_bush[age=3]"; break;
                case 6:                                              // a shed
                    if (lx >= 2 && lx <= 3 && lz >= 2 && lz <= 3) { plan.set(x, y + 1, z, "minecraft:spruce_planks"); plan.set(x, y + 2, z, "minecraft:spruce_planks"); plan.set(x, y + 3, z, "minecraft:spruce_slab[type=bottom]"); planted++; }
                    break;
                case 7: if (lx == 1 && lz == 1) top = "minecraft:composter"; else if (lx == 1 && lz == 2) top = "minecraft:barrel[facing=up]"; break;
                default:
            }
            plan.set(x, y, z, ground);
            if (top != null) { plan.set(x, y + 1, z, top); planted++; }
            taken.add(c);
        }
        return planted;
    }

    private boolean gardenFree(long c) {
        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
        return inside(x, z) && !wet(x, z) && !taken.contains(c) && !lots.contains(c) && !streetLevels.containsKey(c) && !reserved.contains(c) && !plan.ponds.contains(c);
    }

    /**
     * CITY-46 (v51, user 11-17 "扩大街道 还是感觉街道不够宽 导致ai坦克之类的寻路困难"): the cell {@code off} out from {@code st}'s middle at
     * {@code i} on side {@code s} stands in another street's mouth (a street's cell beyond it, 1 or 2 further out): a lamp post or a
     * mast there closed the side street's way onto the main street to a tank (CityTankChecks: the plain town's streets 45% joined).
     */
    private boolean inMouth(CityPlan.Street st, int i, int s, double off) {
        if (p.version < 51) return false;
        for (int d = 1; d <= 2; d++) {
            int x = (int) Math.round(st.x[i] - st.dz[i] * s * (off + d)), z = (int) Math.round(st.z[i] + st.dx[i] * s * (off + d));
            if (streetLevels.containsKey(CityPlan.cell(x, z))) return true;
        }
        return false;
    }

    /** Lamp posts on the outer edge of the pavement every lampEvery blocks, sides alternating. */
    private void lamps(int hw) {
        for (CityPlan.Street st : plan.streets)
            for (int i = 4; i < st.n() - 4; i += p.lampEvery) {
                int s = (i / p.lampEvery) % 2 == 0 ? 1 : -1;
                double off = half(st, hw) + p.pavement;              // CITY-32
                int x = (int) Math.round(st.x[i] - st.dz[i] * s * off), z = (int) Math.round(st.z[i] + st.dx[i] * s * off);
                long c = CityPlan.cell(x, z);
                Integer lev = streetLevels.get(c);
                if (lev == null || plan.kinds.value(c) != 1 || inMouth(st, i, s, off)) continue;
                if (!CityPlan.AIR.equals(plan.get(x, lev + 1, z)) && plan.get(x, lev + 1, z) != null) continue;
                // CITY-15 (audit: 20 street doors with a lamp post right before them): never beside a door
                boolean door = false;
                for (int[] d : CityAngled.STEP) for (int dy = 0; dy <= 1; dy++) { String b = plan.get(x + d[0], lev + 1 + dy, z + d[1]); if (b != null && b.contains("_door[")) door = true; }
                if (door && !p.mut(CityParams.MUT_EMPTY_HOUSES)) continue;
                plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
                plan.set(x, lev + 2, z, "minecraft:stone_brick_wall");
                plan.set(x, lev + 3, z, "minecraft:lantern[hanging=false]");
            }
    }

    // ------------------------------------------------------------------ joins (CITY-16)

    /**
     * CITY-16 (user 11-03, screenshot: a side street meeting the main street over a corner of bare earth): a dry cell in the town
     * that is not built on, with streets on two sides of it (a pocket at a junction, a slot between two streets) or with a street on
     * one side and a lot standing higher on another (the strip between a pavement and a house above it, graded to grass steps before),
     * is paved as pavement at the level that suits its street neighbours best. Four rounds (a paved pocket may close the next one).
     * Returns the cells paved.
     */
    private int joins() {
        int n = 0;
        CityColumns.SetView houses = new CityColumns.SetView(); // every house's and landmark's ground (a landmark's cells are not lots)
        for (CityPlan.House hs : plan.houses) {
            if (hs.cells != null) houses.addAll(hs.cells);
            else for (int x = hs.rect[0]; x <= hs.rect[2]; x++) for (int z = hs.rect[1]; z <= hs.rect[3]; z++) houses.add(CityPlan.cell(x, z));
        }
        for (int round = 0; round < 4; round++) {          // a few rounds: a paved pocket may close the next one, never far
            Map<Long, Integer> add = new HashMap<>();
            int scanned = 0;
            for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
                if ((scanned++ & 511) == 0) CityPlan.checkpoint();
                int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
                for (int[] d : CityAngled.STEP) {
                    int qx = x + d[0], qz = z + d[1];
                    long q = CityPlan.cell(qx, qz);
                    if (add.containsKey(q) || fixed.containsKey(q) || lots.contains(q) || houses.contains(q) || !inside(qx, qz) || wet(qx, qz) || fortZone.contains(q) || plan.ponds.contains(q)) continue;
                    if (taken.contains(q) && built(qx, qz, e.getValue())) continue;   // set aside and used (a tree, a monument); set aside and left empty: paved
                    int streets = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                    int lotAbove = 0;
                    for (int[] d2 : CityAngled.STEP) {
                        long m = CityPlan.cell(qx + d2[0], qz + d2[1]);
                        Integer sl = streetLevels.get(m);
                        if (sl != null) { streets++; lo = Math.min(lo, sl); hi = Math.max(hi, sl); }
                        else if (lots.contains(m)) { Integer fl = fixed.get(m); if (fl != null) lotAbove = Math.max(lotAbove, fl); }
                    }
                    if (streets == 0) continue;
                    // the middle of its neighbours where that is a step of one either way, else level with the lower one (always joined
                    // to a street it touches; the higher side stands over it on a masonry face)
                    int lev = hi - lo <= 2 ? (lo + hi) / 2 : lo;
                    int gr = g(qx, qz);
                    // a slot between streets on opposite sides; a corner where streets of different levels meet (the notches of a
                    // street's stepped edge stay graded ground: paving them only made the next notch, round after round)
                    boolean slot = (streetLevels.containsKey(CityPlan.cell(qx + 1, qz)) && streetLevels.containsKey(CityPlan.cell(qx - 1, qz)))
                            || (streetLevels.containsKey(CityPlan.cell(qx, qz + 1)) && streetLevels.containsKey(CityPlan.cell(qx, qz - 1)));
                    boolean corner = streets >= 2 && hi != lo;
                    boolean strip = lotAbove > lo;
                    if (!slot && !corner && !strip) continue;
                    if (gr - lev > p.blendCut || lev - gr > p.blendFill) continue;   // a deep hole or a tower of fill: left to the grading
                    add.put(q, lev);
                }
            }
            for (Map.Entry<Long, Integer> e : add.entrySet()) {
                long q = e.getKey();
                for (int[] d : CityAngled.STEP)                    // CITY-41: a pocket closed beside a yard path is part of it
                    if (plan.yardPaths.contains(CityPlan.cell(CityPlan.cellX(q) + d[0], CityPlan.cellZ(q) + d[1]))) { plan.yardPaths.add(q); break; }
                pave(q, e.getValue());
                n++;
            }
            if (add.isEmpty()) break;
        }
        return n;
    }

    /** Something the plan builds stands in the column (not just air or earth), from below the street level beside it up. */
    private boolean built(int x, int z, int lev) {
        int gr = g(x, z);
        for (int y = Math.min(gr, lev) - 2; y <= Math.max(gr, lev) + 12; y++) {
            String b = plan.get(x, y, z);
            if (b != null && !CityPlan.AIR.equals(b) && !b.equals("minecraft:dirt") && !b.startsWith("minecraft:grass_block")) return true;
        }
        return false;
    }

    /** CITY-16: every one-block rise between two street cells gets a slab on the lower one (where nothing stands there), whichever street was laid first. */
    private int stepSlabs() {
        int n = 0;
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            String above = plan.get(x, lev + 1, z);
            if (above != null && !CityPlan.AIR.equals(above)) continue;
            for (int[] d : CityAngled.STEP) {
                Integer nb = streetLevels.get(CityPlan.cell(x + d[0], z + d[1]));
                if (nb != null && nb == lev + 1) { plan.set(x, lev + 1, z, "minecraft:smooth_stone_slab[type=bottom]"); n++; break; }
            }
        }
        return n;
    }

    /**
     * CITY-16: where a street or a lot stands two or more above the ground or street beside it, its own column shows that face: the
     * earth in it (the ground it was cut into, the dirt fill under a junction) is faced with masonry down to the lower side, and a
     * pavement over a drop of three or more gets a railing. Returns the blocks faced.
     */
    private int faces() {
        int n = 0;
        for (Map.Entry<Long, Integer> e : fixed.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), top = e.getValue();
            if (!worked(x, z) || t.wet(x, z)) continue;
            Integer kind = plan.kinds.value(c);
            int lowest = top;
            for (int[] d : CityAngled.STEP) {
                int qx = x + d[0], qz = z + d[1];
                long q = CityPlan.cell(qx, qz);
                if (t.wet(qx, qz) || plan.ponds.contains(q)) continue;   // a quay or a basin has its own walls (water itself, not ground set aside)
                Integer hq = h.get(q);
                int s = hq != null ? hq : g(qx, qz);
                lowest = Math.min(lowest, s);
            }
            if (lowest > top - 2) continue;
            for (int y = lowest + 1; y < top; y++) {
                String b = plan.get(x, y, z);
                boolean earth = b == null ? y <= g(x, z) : b.equals("minecraft:dirt") || b.startsWith("minecraft:grass_block") || b.equals("minecraft:coarse_dirt");
                if (!earth) continue;
                plan.set(x, y, z, y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                n++;
            }
            if (kind != null && kind == 1 && lowest <= top - 3 && !lots.contains(c)) {
                // a railing only at the edge of a paved area (three paved neighbours: never across a one-wide path), never beside a door
                int paved = 0;
                boolean door = false;
                for (int[] d : CityAngled.STEP) {
                    if (streetLevels.containsKey(CityPlan.cell(x + d[0], z + d[1]))) paved++;
                    for (int dy = 1; dy <= 2; dy++) { String b = plan.get(x + d[0], top + dy, z + d[1]); if (b != null && b.contains("_door[")) door = true; }
                }
                String above = plan.get(x, top + 1, z);
                if (paved >= 3 && !door && (above == null || CityPlan.AIR.equals(above))) plan.set(x, top + 1, z, "minecraft:stone_brick_wall");
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ helpers

    /** Preserve pre-v40 lamp locations and the old span footprint for journal matching. */
    private boolean spansAsBefore() { return p.version < 40 || p.mut(CityParams.MUT_LOOSE_SPAN); }

    private boolean spanHeld(CityPlan.Street st, int i, int w, int lev0) {
        if (spansAsBefore()) return true;
        for (int l = -w; l <= w; l++) {
            int x = (int) Math.round(st.x[i] - st.dz[i] * l), z = (int) Math.round(st.z[i] + st.dx[i] * l);
            Integer kind = plan.kinds.value(CityPlan.cell(x, z));
            if (Math.abs(l) == w) {
                if (kind == null || kind != 1 || inMouth(st, i, Integer.signum(l), w)) return false;   // CITY-46: no mast in a street's mouth
                String b = plan.get(x, lev0 + 1, z);
                if (b != null && !CityPlan.AIR.equals(b)) return false;
            } else if (kind == null || kind == 2) return false;
        }
        return true;
    }

    /** CITY-15: a pole of the span across the street at sample i (at lateral +-l) would stand beside a door. */
    private boolean poleAtDoor(CityPlan.Street st, int i, int l, int lev0) {
        if (p.mut(CityParams.MUT_EMPTY_HOUSES)) return false;
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            int x = (int) Math.round(st.x[i] - st.dz[i] * l * sgn), z = (int) Math.round(st.z[i] + st.dx[i] * l * sgn);
            for (int[] d : CityAngled.STEP) for (int dy = 1; dy <= 2; dy++) { String b = plan.get(x + d[0], lev0 + dy, z + d[1]); if (b != null && b.contains("_door[")) return true; }
        }
        return false;
    }

    private static int nearest(CityPlan.Street st, double x, double z) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < st.n(); i++) { double d = Math.hypot(st.x[i] - x, st.z[i] - z); if (d < bd) { bd = d; best = i; } }
        return best;
    }

    /** Deterministic choice by position (paving patterns do not depend on the order things were laid). */
    static String pick(int x, int z, String... ids) {
        long hsh = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        hsh ^= hsh >>> 31;
        return ids[(int) Math.floorMod(hsh, ids.length)];
    }
}

