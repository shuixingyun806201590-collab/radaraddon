package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * CITY-36 (user 11-13 "研究一下怎么做自然景观 ... 学习一定要全面"; docs/ai/research/2026-11-13-city-fringe-landscape.md): what lies
 * between a town's fields and the land beyond it as a Dutch town's fringe has it, by the land's climate (the biome round the town,
 * {@link CityParams#climate}): a tree row along the road where it leaves the town (laan, F7), copses on the wild and steep ground
 * the fields left (bosjes; the wood's edge in shrubs, its floor in litter: N6, M4), reeds, lily pads, water weed and willows at the
 * water's edge (N7, F9), boulders on the steep ground (M5), dead bushes and cactus on dry land. The land itself is not touched -
 * it is the biome's already: only on the ground as it lay (not graded), dry, free of the town and its fields, within the ground the
 * town reads (its radius + CityFarms.OUT).
 * Pure; laid after the fields; the plan's nature cells in {@link CityPlan#nature}.
 */
public final class CityNature {
    private CityNature() {}

    // ------------------------------------------------------------------ climates (the biome round the town)

    public static final int TEMPERATE = 0, BIRCH = 1, DARK = 2, TAIGA = 3, SNOWY = 4, DESERT = 5, BADLANDS = 6, SAVANNA = 7, JUNGLE = 8,
            SWAMP = 9, CHERRY = 10, HIGHLAND = 11;
    public static final String[] CLIMATES = {"temperate", "birch", "dark", "taiga", "snowy", "desert", "badlands", "savanna", "jungle", "swamp",
            "cherry", "highland"};

    /** The climate of a vanilla biome (its id's path, "minecraft:" left off); temperate for anything not known (a mod's biome). */
    public static int climate(String biome) {
        String b = biome.toLowerCase(java.util.Locale.ROOT);
        if (b.contains("badlands") || b.contains("mesa")) return BADLANDS;
        if (b.contains("desert") || b.contains("dune")) return DESERT;
        if (b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("tundra")) return SNOWY;
        if (b.contains("jungle") || b.contains("bamboo") || b.contains("rainforest")) return JUNGLE;
        if (b.contains("savanna") || b.contains("steppe")) return SAVANNA;
        if (b.contains("swamp") || b.contains("mangrove") || b.contains("marsh")) return SWAMP;
        if (b.contains("cherry")) return CHERRY;
        if (b.contains("taiga") || b.contains("grove") || b.contains("spruce") || b.contains("pine")) return TAIGA;
        if (b.contains("dark_forest")) return DARK;
        if (b.contains("birch")) return BIRCH;
        if (b.contains("windswept") || b.contains("stony") || b.contains("peak") || b.contains("slopes")) return HIGHLAND;
        return TEMPERATE;
    }

    /**
     * The turf over ground the town cuts or fills (v42; CITY-26's grass everywhere before: a desert town's earthworks in grass). Snow
     * country keeps grass: snow falls on it and the game whitens it then.
     */
    public static String turf(int climate) {
        return switch (climate) {
            case DESERT -> "minecraft:sand";
            case BADLANDS -> "minecraft:red_sand";
            default -> "minecraft:grass_block[snowy=false]";
        };
    }

    /** Dry land: no leaves grow there (no hedges, no orchards, no woods). */
    public static boolean dry(int climate) {
        return climate == DESERT || climate == BADLANDS;
    }

    /** The leaves of the land's own hedges and shrubs (temperate: oak). */
    public static String hedgeLeaves(int climate) {
        return "minecraft:" + new Plants(climate).shrubLeaves + "[distance=1,persistent=true]";
    }

    // ------------------------------------------------------------------ the layer

    /** Kinds counted by {@link #lay}: avenue trees, wood trees, shrubs, reeds, lily pads and weed, willows, boulders, dry plants. */
    public static final int AVENUE = 0, WOOD = 1, SHRUB = 2, REED = 3, LILY = 4, WILLOW = 5, BOULDER = 6, DRY = 7;
    public static final String[] KINDS = {"avenue", "wood", "shrub", "reed", "lily", "willow", "boulder", "dry"};

    /** Free natural ground at least this far from what the town and its fields took (8-neighbour steps): a crown clears them. */
    static final int CLEAR = 3;

    /**
     * Lays the layer round the town at (cx, cz) of p's radius and climate: {@code s} the town's graded surface (null: none), {@code u}
     * the land as it lay, {@code keepOff} the ground of the town's own nothing is written on (the ways in and out). Returns what it
     * laid by kind (KINDS).
     */
    public static int[] lay(CityPlan plan, CityGrading.Surface s, CityTerrain u, CityParams p, int cx, int cz, long seed, Set<Long> keepOff) {
        int r = p.radius, climate = p.mut(CityParams.MUT_ONE_CLIMATE) ? TEMPERATE : p.climate;
        boolean anywhere = p.mut(CityParams.MUT_NATURE_ANYWHERE);
        int[] count = new int[KINDS.length];
        int half = r + CityFarms.OUT, n = 2 * half + 1, x0 = cx - half, z0 = cz - half;
        Random rng = new Random(seed ^ 0x9A7EL);
        // what is taken: every column the plan writes (the town, its fields), the corridors kept for the road and the railway
        int[] taken = plan.columnDistances(keepOff, x0, z0, n, EIGHT, anywhere ? 0 : 39, 40);
        int[] dist = anywhere ? distance(java.util.Set.of(), x0, z0, n, 40) : taken;
        boolean[] free = new boolean[n * n];
        int[] ground = new int[n * n];
        for (int i = 1; i < n - 1; i++)
            for (int j = 1; j < n - 1; j++) {
                int c = i * n + j, x = x0 + i, z = z0 + j;
                if (Math.hypot(x - cx, z - cz) > half - 1) continue;
                int g = u.ground(x, z), l = s == null ? Integer.MIN_VALUE : s.at(x, z);
                ground[c] = g;
                if (u.wet(x, z) || u.blocked(x, z)) continue;
                if (!anywhere && ((l != Integer.MIN_VALUE && l != g) || dist[c] == 0)) continue;
                free[c] = true;
            }
        Plants pl = new Plants(climate);
        Set<Long> crown = new HashSet<>();                       // columns a crown or a plant took (trees keep apart)
        LongPredicate leafOk = c -> {
            int i = CityPlan.cellX(c) - x0, j = CityPlan.cellZ(c) - z0;
            return i >= 0 && j >= 0 && i < n && j < n && free[i * n + j] && dist[i * n + j] >= 2;
        };
        // 1. the tree row along a street where it runs through open land (the main street out to the road, a street across a bay)
        if (pl.avenue != null) {
            List<int[]> spots = new ArrayList<>();
            for (var e : plan.street.entrySet()) {
                int sx = CityPlan.cellX(e.getKey()), sz = CityPlan.cellZ(e.getKey());
                for (int[] d : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
                    int x = sx + d[0], z = sz + d[1], i = x - x0, j = z - z0;
                    if (i < 1 || j < 1 || i >= n - 1 || j >= n - 1 || !free[i * n + j] || dist[i * n + j] < 2 || dist[i * n + j] > 3) continue;
                    if (Math.abs(ground[i * n + j] - e.getValue()) > 2) continue;   // beside the road, not down a bank
                    spots.add(new int[]{x, z});
                }
            }
            java.util.Collections.shuffle(spots, rng);
            List<int[]> planted = new ArrayList<>();
            for (int[] q : spots) {
                boolean near = false;
                for (int[] t : planted) if (Math.abs(t[0] - q[0]) < 7 && Math.abs(t[1] - q[1]) < 7 && Math.hypot(t[0] - q[0], t[1] - q[1]) < 7) { near = true; break; }
                if (near || rng.nextDouble() < 0.08) continue;             // a gap here and there (F7)
                planted.add(q);
                int g = u.ground(q[0], q[1]);
                pl.tree(plan, pl.avenue, q[0], g + 1, q[1], rng, leafOk, crown);
                count[AVENUE]++;
            }
        }
        // 2. copses on the wild ground the fields left: a noise mask, trees Poisson-spread, the wood's edge in shrubs, its floor
        double[] wave = new double[6];
        for (int k = 0; k < wave.length; k++) wave[k] = rng.nextDouble() * 1000;
        if (pl.wood.length > 0) {
            boolean[] wood = new boolean[n * n];
            for (int c = 0; c < n * n; c++) {
                if (!free[c] || dist[c] < CLEAR) continue;
                int x = x0 + c / n, z = z0 + c % n;
                double m = noise(x / 23.0 + wave[0], z / 23.0 + wave[1]) * 0.65 + noise(x / 9.0 + wave[2], z / 9.0 + wave[3]) * 0.35;
                if (steep(u, x, z)) m += 0.12;                         // the steep ground the plough left is wooded first
                wood[c] = m > pl.woodLevel;
            }
            List<int[]> trees = new ArrayList<>();
            List<Integer> cells = new ArrayList<>();
            for (int c = 0; c < n * n; c++) if (wood[c]) cells.add(c);
            java.util.Collections.shuffle(cells, rng);
            for (int c : cells) {
                int x = x0 + c / n, z = z0 + c % n;
                int edge = 0;
                for (int[] d : EIGHT) { int m = c + d[0] * n + d[1]; if (m < 0 || m >= n * n || !wood[m]) edge++; }
                if (edge > 0) {                                        // the wood's edge: shrubs (N6's mantle), a few
                    if (rng.nextDouble() < 0.18 && !crown.contains(CityPlan.cell(x, z))) { pl.shrub(plan, x, ground[c] + 1, z, rng); crown.add(CityPlan.cell(x, z)); count[SHRUB]++; }
                    continue;
                }
                boolean near = false;
                for (int[] t : trees) if (Math.abs(t[0] - x) < pl.spacing && Math.abs(t[1] - z) < pl.spacing && Math.hypot(t[0] - x, t[1] - z) < pl.spacing) { near = true; break; }
                if (near || crown.contains(CityPlan.cell(x, z))) continue;
                trees.add(new int[]{x, z});
                String[] species = pl.wood[rng.nextInt(pl.wood.length)];
                pl.tree(plan, species, x, ground[c] + 1, z, rng, leafOk, crown);
                count[WOOD]++;
            }
            for (int c : cells) {                                      // the floor: litter in patches, ferns in the shade
                int x = x0 + c / n, z = z0 + c % n;
                if (pl.floor != null && noise(x / 5.0 + wave[4], z / 5.0 + wave[5]) > 0.62 && plan.get(x, ground[c] + 1, z) == null) plan.set(x, ground[c], z, pl.floor);
                if (pl.fern != null && rng.nextDouble() < 0.07 && plan.get(x, ground[c] + 1, z) == null) plan.set(x, ground[c] + 1, z, pl.fern);
                plan.natureCells.add(CityPlan.cell(x, z));
            }
        }
        // 3. the water's edge: reeds on a low bank, lily pads and weed in the shallows, willows behind
        List<int[]> willows = new ArrayList<>();
        for (int c = 0; c < n * n; c++) {
            if (!free[c] || dist[c] < 2) continue;
            int x = x0 + c / n, z = z0 + c % n, g = ground[c];
            int flush = 0;
            for (int[] d : FOUR) { int qx = x + d[0], qz = z + d[1]; if (u.wet(qx, qz) && u.water(qx, qz) == g) flush++; }
            if (flush == 0) continue;
            if (pl.reed && noise(x / 4.0 + wave[1], z / 4.0 + wave[0]) > 0.45 && plan.get(x, g + 1, z) == null) {
                plan.set(x, g, z, pl.bank);
                int h = 2 + rng.nextInt(2);
                for (int y = g + 1; y <= g + h; y++) plan.set(x, y, z, "minecraft:sugar_cane");
                plan.natureCells.add(CityPlan.cell(x, z));
                crown.add(CityPlan.cell(x, z));                       // no boulder over a cane's bank
                count[REED]++;
            } else if (pl.willow != null) {
                boolean near = false;
                for (int[] t : willows) if (Math.abs(t[0] - x) < 11 && Math.abs(t[1] - z) < 11) { near = true; break; }
                if (!near && dist[c] >= CLEAR && !crown.contains(CityPlan.cell(x, z))) {
                    willows.add(new int[]{x, z});
                    pl.tree(plan, pl.willow, x, g + 1, z, rng, leafOk, crown);
                    count[WILLOW]++;
                }
            }
        }
        if (pl.lily) {                                                 // the shallows by a bank the town left alone
            for (int i = 1; i < n - 1; i++)
                for (int j = 1; j < n - 1; j++) {
                    int x = x0 + i, z = z0 + j;
                    if (!u.wet(x, z) || Math.hypot(x - cx, z - cz) > half - 1) continue;
                    int w = u.water(x, z), depth = w - u.ground(x, z);
                    boolean bank = false;
                    for (int[] d : FOUR) { int m = (i + d[0]) * n + j + d[1]; if (free[m]) bank = true; }
                    if (!bank || depth < 1 || depth > 3) continue;
                    long c = CityPlan.cell(x, z);
                    if (taken[i * n + j] == 0) continue;
                    if (depth <= 2 && noise(x / 3.0 + wave[2], z / 3.0 + wave[4]) > 0.58 && plan.get(x, w + 1, z) == null) { plan.set(x, w + 1, z, "minecraft:lily_pad"); count[LILY]++; plan.natureCells.add(c); }
                    else if (depth >= 2 && rng.nextDouble() < 0.3) { plan.set(x, u.ground(x, z) + 1, z, "minecraft:seagrass"); count[LILY]++; plan.natureCells.add(c); }
                }
        }
        // 4. boulders on the steep ground, a few together (M5), with scree at their foot
        List<int[]> rocks = new ArrayList<>();
        for (int c = 0; c < n * n; c++) {
            if (!free[c] || dist[c] < 2) continue;
            int x = x0 + c / n, z = z0 + c % n;
            if (!steep(u, x, z) || crown.contains(CityPlan.cell(x, z))) continue;
            boolean near = false;
            for (int[] t : rocks) if (Math.abs(t[0] - x) < 14 && Math.abs(t[1] - z) < 14) { near = true; break; }
            if (near || rng.nextDouble() > 0.25) continue;
            rocks.add(new int[]{x, z});
            int k = 1 + rng.nextInt(3);
            for (int b = 0; b < k; b++) {
                int bx = x + rng.nextInt(5) - 2, bz = z + rng.nextInt(5) - 2, rad = 1 + rng.nextInt(2);
                if (!freeAt(free, dist, x0, z0, n, bx, bz)) continue;
                boulder(plan, u, pl, bx, bz, rad, rng, free, dist, x0, z0, n, crown);
                count[BOULDER]++;
            }
        }
        // 5. dry land: dead bushes, a cactus now and then
        if (pl.dry != null) {
            for (int c = 0; c < n * n; c++) {
                if (!free[c] || dist[c] < 2) continue;
                int x = x0 + c / n, z = z0 + c % n, g = ground[c];
                if (crown.contains(CityPlan.cell(x, z)) || plan.get(x, g + 1, z) != null) continue;
                double roll = rng.nextDouble();
                if (roll < 0.035) { plan.set(x, g + 1, z, pl.dry); count[DRY]++; plan.natureCells.add(CityPlan.cell(x, z)); }
                else if (pl.cactus && roll < 0.042 && cactusRoom(plan, u, x, g, z)) {
                    plan.set(x, g, z, "minecraft:sand");
                    int h = 1 + rng.nextInt(3);
                    for (int y = g + 1; y <= g + h; y++) plan.set(x, y, z, "minecraft:cactus");
                    crown.add(CityPlan.cell(x, z));                   // nothing beside a cactus (it breaks on a solid side)
                    for (int[] d : FOUR) crown.add(CityPlan.cell(x + d[0], z + d[1]));
                    count[DRY]++;
                    plan.natureCells.add(CityPlan.cell(x, z));
                }
            }
        }
        return count;
    }

    static boolean freeAt(boolean[] free, int[] dist, int x0, int z0, int n, int x, int z) {
        int i = x - x0, j = z - z0;
        return i >= 1 && j >= 1 && i < n - 1 && j < n - 1 && free[i * n + j] && dist[i * n + j] >= 2;
    }

    /** A cactus needs air on its four sides (it breaks beside a block). */
    static boolean cactusRoom(CityPlan plan, CityTerrain u, int x, int g, int z) {
        for (int[] d : FOUR) {
            int qx = x + d[0], qz = z + d[1];
            if (u.ground(qx, qz) > g || u.wet(qx, qz)) return false;
            for (int y = g + 1; y <= g + 3; y++) { String b = plan.get(qx, y, qz); if (b != null && !CityPlan.AIR.equals(b)) return false; }
        }
        return true;
    }

    /** A column whose ground drops 2 or more to a neighbour (8-neighbour). */
    static boolean steep(CityTerrain u, int x, int z) {
        int g = u.ground(x, z);
        for (int[] d : EIGHT) if (Math.abs(u.ground(x + d[0], z + d[1]) - g) >= 2) return true;
        return false;
    }

    static void boulder(CityPlan plan, CityTerrain u, Plants pl, int bx, int bz, int rad, Random rng, boolean[] free, int[] dist, int x0, int z0, int n, Set<Long> crown) {
        int g = u.ground(bx, bz);
        for (int dx = -rad; dx <= rad; dx++)
            for (int dz = -rad; dz <= rad; dz++) {
                int x = bx + dx, z = bz + dz;
                if (!freeAt(free, dist, x0, z0, n, x, z) || crown.contains(CityPlan.cell(x, z))) continue;   // not over a tree, a cane
                int gx = u.ground(x, z);
                for (int dy = -1; dy <= rad; dy++) {
                    double e = (dx * dx + dz * dz) / (double) (rad * rad) + (dy * dy) / (double) ((rad + 0.5) * (rad + 0.5));
                    if (e > 1.05) continue;
                    int y = g + dy;
                    if (y < gx - 1) continue;                          // half sunk at most
                    plan.set(x, y, z, pl.rock[rng.nextInt(pl.rock.length)]);
                }
                crown.add(CityPlan.cell(x, z));
                plan.natureCells.add(CityPlan.cell(x, z));
            }
        for (int k = 0; k < 3; k++) {                                  // scree
            int x = bx + rng.nextInt(2 * rad + 3) - rad - 1, z = bz + rng.nextInt(2 * rad + 3) - rad - 1;
            if (!freeAt(free, dist, x0, z0, n, x, z) || crown.contains(CityPlan.cell(x, z)) || plan.get(x, u.ground(x, z) + 1, z) != null) continue;
            plan.set(x, u.ground(x, z), z, pl.scree);
            plan.natureCells.add(CityPlan.cell(x, z));
        }
    }

    // ------------------------------------------------------------------ plants by climate

    /** Tree species: {log, leaves, shape}; shapes below. */
    static final String ROUND = "round", SLIM = "slim", CONE = "cone", BROAD = "broad", FLAT = "flat", TALL = "tall", WILLOW_SHAPE = "willow", CLOUD = "cloud", PINE = "pine";

    static final class Plants {
        final String[] avenue, willow;
        final String[][] wood;
        final double woodLevel;
        final int spacing;
        final String floor, fern, bank, scree, dry;
        final String[] rock;
        final boolean reed, lily, cactus;
        final String shrubLeaves;

        Plants(int climate) {
            String[] oak = {"oak_log", "oak_leaves", ROUND}, birch = {"birch_log", "birch_leaves", SLIM}, spruce = {"spruce_log", "spruce_leaves", CONE},
                    pine = {"spruce_log", "spruce_leaves", PINE}, dark = {"dark_oak_log", "dark_oak_leaves", BROAD}, acacia = {"acacia_log", "acacia_leaves", FLAT},
                    jungle = {"jungle_log", "jungle_leaves", TALL}, cherry = {"cherry_log", "cherry_leaves", CLOUD}, willowOak = {"oak_log", "oak_leaves", WILLOW_SHAPE};
            String[][] w;
            double lvl = 0.6;
            String av = null, wl = null, fl = null, fe = null, bk = "minecraft:dirt", sc = "minecraft:gravel", dr = null, sh = "oak_leaves";
            String[] rk = {"minecraft:mossy_cobblestone", "minecraft:andesite", "minecraft:stone", "minecraft:cobblestone"};
            boolean rd = true, ly = true, ca = false;
            int sp = 5;
            switch (climate) {
                case BIRCH -> { w = new String[][]{birch, birch, oak}; av = "birch"; wl = "willow"; fl = "minecraft:coarse_dirt"; fe = "minecraft:fern"; sp = 4; sh = "birch_leaves"; }
                case DARK -> { w = new String[][]{dark, dark, oak}; av = "oak"; wl = "willow"; fl = "minecraft:podzol"; fe = "minecraft:fern"; sp = 6; lvl = 0.5; sh = "dark_oak_leaves"; }
                case TAIGA -> { w = new String[][]{spruce, spruce, pine}; av = "spruce"; fl = "minecraft:podzol"; fe = "minecraft:fern"; sp = 4; lvl = 0.5; sh = "spruce_leaves"; ly = false; rk = new String[]{"minecraft:mossy_cobblestone", "minecraft:cobblestone", "minecraft:stone"}; }
                case SNOWY -> { w = new String[][]{spruce, pine}; av = "spruce"; fl = null; sp = 5; lvl = 0.62; sh = "spruce_leaves"; rd = false; ly = false; rk = new String[]{"minecraft:stone", "minecraft:andesite", "minecraft:cobblestone"}; sc = "minecraft:gravel"; }
                case DESERT -> { w = new String[][]{}; av = null; dr = "minecraft:dead_bush"; ca = true; ly = false; bk = "minecraft:sand"; rk = new String[]{"minecraft:sandstone", "minecraft:smooth_sandstone", "minecraft:sandstone"}; sc = "minecraft:sand"; }
                case BADLANDS -> { w = new String[][]{}; av = null; dr = "minecraft:dead_bush"; ly = false; rd = false; rk = new String[]{"minecraft:terracotta", "minecraft:orange_terracotta", "minecraft:red_terracotta", "minecraft:brown_terracotta"}; sc = "minecraft:red_sand"; }
                case SAVANNA -> { w = new String[][]{acacia}; av = "acacia"; sp = 9; lvl = 0.72; ly = false; sh = "acacia_leaves"; rk = new String[]{"minecraft:andesite", "minecraft:stone", "minecraft:coarse_dirt"}; sc = "minecraft:coarse_dirt"; }
                case JUNGLE -> { w = new String[][]{jungle, jungle, oak}; av = "jungle"; fl = "minecraft:podzol"; fe = "minecraft:fern"; sp = 5; lvl = 0.45; sh = "jungle_leaves"; rk = new String[]{"minecraft:mossy_cobblestone", "minecraft:mossy_stone_bricks", "minecraft:moss_block"}; }
                case SWAMP -> { w = new String[][]{willowOak, oak}; av = "willow"; wl = "willow"; fl = "minecraft:mud"; fe = null; sp = 6; lvl = 0.58; bk = "minecraft:mud"; rk = new String[]{"minecraft:mossy_cobblestone", "minecraft:cobblestone"}; }
                case CHERRY -> { w = new String[][]{cherry, cherry, birch}; av = "cherry"; wl = null; fl = null; fe = null; sp = 5; sh = "cherry_leaves"; }
                case HIGHLAND -> { w = new String[][]{spruce, oak, pine}; av = "spruce"; fl = "minecraft:coarse_dirt"; fe = "minecraft:fern"; sp = 5; lvl = 0.6; sh = "spruce_leaves"; rk = new String[]{"minecraft:stone", "minecraft:andesite", "minecraft:gravel", "minecraft:cobblestone"}; }
                default -> { w = new String[][]{oak, oak, birch}; av = "oak"; wl = "willow"; fl = "minecraft:coarse_dirt"; fe = "minecraft:fern"; sp = 5; }
            }
            wood = w;
            avenue = av == null ? null : switch (av) {
                case "birch" -> birch; case "spruce" -> spruce; case "acacia" -> acacia; case "jungle" -> jungle; case "willow" -> willowOak; case "cherry" -> cherry; default -> oak;
            };
            willow = wl == null ? null : willowOak;
            woodLevel = lvl; spacing = sp; floor = fl; fern = fe; bank = bk; scree = sc; dry = dr; rock = rk; reed = rd; lily = ly; cactus = ca; shrubLeaves = sh;
        }

        void shrub(CityPlan plan, int x, int y, int z, Random rng) {
            String leaves = "minecraft:" + shrubLeaves + "[distance=1,persistent=true]";
            plan.set(x, y, z, leaves);
            if (rng.nextBoolean()) plan.set(x, y + 1, z, leaves);
        }

        /** A tree standing on (x, y - 1, z): its trunk, its crown on columns {@code ok} takes (into air), its columns into {@code crown}. */
        void tree(CityPlan plan, String[] sp, int x, int y, int z, Random rng, LongPredicate ok, Set<Long> crown) {
            String log = "minecraft:" + sp[0] + "[axis=y]", leaves = "minecraft:" + sp[1] + "[distance=1,persistent=true]";
            String shape = sp[2];
            int trunk;
            switch (shape) {
                case SLIM -> trunk = 5 + rng.nextInt(3);
                case CONE -> trunk = 7 + rng.nextInt(4);
                case PINE -> trunk = 8 + rng.nextInt(4);
                case BROAD -> trunk = 5 + rng.nextInt(2);
                case FLAT -> trunk = 4 + rng.nextInt(2);
                case TALL -> trunk = 8 + rng.nextInt(5);
                case WILLOW_SHAPE -> trunk = 4 + rng.nextInt(2);
                case CLOUD -> trunk = 4 + rng.nextInt(2);
                default -> trunk = 5 + rng.nextInt(3);
            }
            for (int k = 0; k < trunk; k++) plan.set(x, y + k, z, log);
            crown.add(CityPlan.cell(x, z));
            plan.natureCells.add(CityPlan.cell(x, z));
            int top = y + trunk;
            for (int dx = -4; dx <= 4; dx++)
                for (int dz = -4; dz <= 4; dz++)
                    for (int dy = -6; dy <= 4; dy++) {
                        int r2 = dx * dx + dz * dz;
                        boolean in = switch (shape) {
                            case SLIM -> dy >= -3 && dy <= 1 && r2 <= (dy == 1 ? 1 : 3) + (dy == -1 ? 1 : 0);
                            case CONE -> dy >= -5 && dy <= 1 && r2 <= Math.max(0, (2.6 - (dy + 5) * 0.42)) * Math.max(0, (2.6 - (dy + 5) * 0.42)) + 0.5;
                            case PINE -> dy >= -2 && dy <= 0 && r2 <= (dy == 0 ? 2 : 6);
                            case BROAD -> dy >= -2 && dy <= 1 && r2 <= (dy == 1 ? 8 : 13);
                            case FLAT -> dy >= 0 && dy <= 1 && r2 <= (dy == 1 ? 5 : 12) && !(dy == 0 && r2 <= 2);
                            case TALL -> dy >= -3 && dy <= 1 && r2 + (dy + 1) * (dy + 1) <= 10;
                            case WILLOW_SHAPE -> dy >= -2 && dy <= 1 && r2 + (dy + 0.5) * (dy + 0.5) * 2 <= 12;
                            case CLOUD -> dy >= -2 && dy <= 1 && r2 + (dy + 0.5) * (dy + 0.5) * 3 <= 11;
                            default -> dy >= -3 && dy <= 1 && r2 + (dy + 1) * (dy + 1) <= 8;
                        };
                        if (!in || (r2 == 0 && dy < 0)) continue;
                        long c = CityPlan.cell(x + dx, z + dz);
                        if (r2 > 0 && !ok.test(c)) continue;
                        int yy = top + dy;
                        String cur = plan.get(x + dx, yy, z + dz);
                        if (cur != null && !CityPlan.AIR.equals(cur)) continue;
                        plan.set(x + dx, yy, z + dz, leaves);
                        crown.add(c);
                        plan.natureCells.add(c);
                        if (shape.equals(WILLOW_SHAPE) && dy == -2 && r2 >= 5 && rng.nextDouble() < 0.35) {   // hanging vines at the crown's rim
                            String under = plan.get(x + dx, yy - 1, z + dz);   // one under the leaf: a vine hangs on a full block only
                            if (under == null) plan.set(x + dx, yy - 1, z + dz, "minecraft:vine[up=true]");
                        }
                    }
        }
    }

    // ------------------------------------------------------------------ helpers

    static final int[][] FOUR = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    static final int[][] EIGHT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** 8-neighbour steps from the taken columns (capped at {@code cap}). */
    static int[] distance(Set<Long> taken, int x0, int z0, int n, int cap) {
        int[] dist = new int[n * n];
        java.util.Arrays.fill(dist, cap);
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        for (long c : taken) {
            int i = CityPlan.cellX(c) - x0, j = CityPlan.cellZ(c) - z0;
            if (i < 0 || j < 0 || i >= n || j >= n || dist[i * n + j] == 0) continue;
            dist[i * n + j] = 0;
            q.add(i * n + j);
        }
        while (!q.isEmpty()) {
            int c = q.poll(), i = c / n, j = c % n;
            if (dist[c] + 1 >= cap) continue;
            for (int[] d : EIGHT) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n || dist[a * n + b] <= dist[c] + 1) continue;
                dist[a * n + b] = dist[c] + 1;
                q.add(a * n + b);
            }
        }
        return dist;
    }

    /** Value noise in 0..1, smooth (cosine-eased lattice). */
    static double noise(double x, double z) {
        int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
        double fx = x - xi, fz = z - zi;
        double u = (1 - Math.cos(fx * Math.PI)) / 2, v = (1 - Math.cos(fz * Math.PI)) / 2;
        double a = lattice(xi, zi), b = lattice(xi + 1, zi), c = lattice(xi, zi + 1), d = lattice(xi + 1, zi + 1);
        return (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v;
    }

    static double lattice(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }
}
