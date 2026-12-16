package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * CITY-34 (user 11-12 "要么就是做一点城市边缘建筑 大农田或者农厂之类的？我也不太知道城市边缘会有什么建筑"): the land round a town -
 * between what it builds and its edge - as a Dutch town's fringe (stadsrand) has it: fields in strips with a ditch every ninth row
 * (akkers, sloten), fenced pastures with hay bales (weilanden), orchards (boomgaarden), allotments with their sheds (volkstuinen),
 * glasshouses (kassen) and a farmstead's barn with its haystack (boerderij, hooiberg). Laid on the ground as it lies (after the grade
 * is given back: CityGrading.release), in the town's leftover land and on round it beyond its radius, never on the town's ground, the
 * station's, the airport's or the fort's, the way the road and the railway come in, on water or steep ground; parcels of their own
 * shapes, some left wild, the outer limit wavering - the fields fade into the land, no ring.
 * Pure; the plan's farm cells in {@link CityPlan#farm}.
 */
public final class CityFarms {
    private CityFarms() {}

    /** How far from what is built the fields start; how near a parcel's seeds stand at most; parcels smaller are left wild. */
    static final int GAP = 5, SPACING = 17, MIN_CELLS = 40;
    /**
     * How far beyond the radius the fields go at most (the outer limit wavers between 0.3 and all of it): within the ground the town
     * reads round it (CityHeights.span: the radius + 30). The roads and the railway clear them where they come through
     * (campaign.CampaignRoadGround: the town's blocks are ground to them, only its fixtures are kept).
     */
    public static final int OUT = 24;
    /** Kinds of parcel. */
    static final int WILD = 0, ARABLE = 1, PASTURE = 2, ORCHARD = 3, ALLOTMENT = 4, GLASS = 5, FARMSTEAD = 6;
    static final String[] NAMES = {"wild", "arable", "pasture", "orchard", "allotment", "glass", "farmstead"};
    static final String[] CROPS = {"minecraft:wheat[age=7]", "minecraft:carrots[age=7]", "minecraft:potatoes[age=7]", "minecraft:beetroots[age=3]"};

    /**
     * Lays the fringe: the ground as it now is ({@code s}: graded within the town, as it lay beyond), the land ({@code u}), the town
     * round (cx, cz) within radius r. Returns the parcels laid by kind (index: the kinds above).
     */
    public static int[] lay(CityPlan plan, CityGrading.Surface s, CityTerrain u, int cx, int cz, int r, long seed, Set<Long> keepOff, int climate) {
        int[] count = new int[NAMES.length];
        // CITY-36 (v42): hedged in the land's own leaves (spruce in the north, acacia on the savanna); on dry land walled in its
        // stone, no orchards; a cold land's orchards limes only (no cherry in the snow)
        String hedge = CityNature.dry(climate) ? (climate == CityNature.BADLANDS ? "minecraft:red_sandstone_wall" : "minecraft:sandstone_wall") : CityNature.hedgeLeaves(climate);
        boolean cold = climate == CityNature.SNOWY || climate == CityNature.TAIGA;
        int half = r + OUT + 2, n = 2 * half + 1, x0 = cx - half, z0 = cz - half;   // the town's square and the fringe beyond it
        // what is built (every column the plan writes) and the ground kept off; how far each column is from them (4-neighbour)
        int[] dist = new int[n * n];
        java.util.Arrays.fill(dist, Integer.MAX_VALUE);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        Set<Long> built = new HashSet<>();
        plan.forEach((x, y, z, st) -> built.add(CityPlan.cell(x, z)));
        built.addAll(keepOff);
        for (long c : built) {
            int i = CityPlan.cellX(c) - x0, j = CityPlan.cellZ(c) - z0;
            if (i < 0 || j < 0 || i >= n || j >= n || dist[i * n + j] == 0) continue;
            dist[i * n + j] = 0;
            q.add(i * n + j);
        }
        while (!q.isEmpty()) {
            int c = q.poll(), i = c / n, j = c % n;
            if (dist[c] >= 200) continue;
            for (int[] d : FOUR) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n || dist[a * n + b] != Integer.MAX_VALUE) continue;
                dist[a * n + b] = dist[c] + 1;
                q.add(a * n + b);
            }
        }
        Random rng = new Random(seed ^ 0xFA4AL);
        double[] wave = new double[8];
        for (int k = 0; k < wave.length; k++) wave[k] = rng.nextDouble() * 2 * Math.PI;
        // the land open to them: dry, the ground as it lay (not graded), gentle (a block to each neighbour at most), within the
        // wavering limit, GAP and more from what is built
        boolean[] open = new boolean[n * n];
        for (int i = 1; i < n - 1; i++)
            for (int j = 1; j < n - 1; j++) {
                int c = i * n + j, x = x0 + i, z = z0 + j;
                if (dist[c] < GAP || dist[c] == Integer.MAX_VALUE) continue;
                double d = Math.hypot(x - cx, z - cz), a = Math.atan2(z - cz, x - cx);
                double w = 0.5 + 0.25 * Math.cos(3 * a + wave[0]) + 0.15 * Math.cos(5 * a + wave[1]) + 0.1 * Math.cos(9 * a + wave[2]);
                if (r >= CityParams.TOWN_RADIUS && d > r - 6) continue; // future roads can skirt the town before their routes are known
                if (d > r + OUT * (0.3 + 0.7 * w)) continue;          // the outer limit wavers: R + 7 to R + 24
                int g = u.ground(x, z), l = s.at(x, z);
                if (u.water(x, z) > g || u.blocked(x, z) || (l != Integer.MIN_VALUE && l != g)) continue;
                boolean gentle = true;
                for (int[] e : FOUR) {
                    int qx = x + e[0], qz = z + e[1];
                    if (Math.abs(u.ground(qx, qz) - g) > 1 || u.water(qx, qz) > u.ground(qx, qz)) { gentle = false; break; }
                }
                if (gentle) open[c] = true;
            }
        int spacing = plan.region == null ? SPACING : plan.region.fieldSpacing();
        // parcels: seeds spacing apart over the open land (in a shuffled order: no grid), each open cell to its nearest seed
        List<int[]> seeds = new ArrayList<>();
        List<Integer> cells = new ArrayList<>();
        for (int c = 0; c < n * n; c++) if (open[c]) cells.add(c);
        java.util.Collections.shuffle(cells, rng);
        for (int c : cells) {
            int x = c / n, z = c % n;
            boolean far = true;
            for (int[] sd : seeds) if (Math.abs(sd[0] - x) < spacing && Math.abs(sd[1] - z) < spacing && Math.hypot(sd[0] - x, sd[1] - z) < spacing) { far = false; break; }
            if (far) seeds.add(new int[]{x, z});
        }
        if (seeds.isEmpty()) return count;
        int[] owner = new int[n * n];
        java.util.Arrays.fill(owner, -1);
        int cellSize = spacing;
        Map<Long, List<Integer>> grid = new HashMap<>();
        for (int k = 0; k < seeds.size(); k++) grid.computeIfAbsent(((long) (seeds.get(k)[0] / cellSize) << 32) | (seeds.get(k)[1] / cellSize), v -> new ArrayList<>()).add(k);
        List<List<Integer>> parcels = new ArrayList<>();
        for (int k = 0; k < seeds.size(); k++) parcels.add(new ArrayList<>());
        for (int c : cells) {
            int i = c / n, j = c % n, best = -1;
            double bd = Double.MAX_VALUE;
            for (int gi = i / cellSize - 2; gi <= i / cellSize + 2; gi++)
                for (int gj = j / cellSize - 2; gj <= j / cellSize + 2; gj++)
                    for (int k : grid.getOrDefault(((long) gi << 32) | gj, List.of())) {
                        double dd = Math.hypot(seeds.get(k)[0] - i, seeds.get(k)[1] - j);
                        if (dd < bd) { bd = dd; best = k; }
                    }
            if (best >= 0 && bd <= spacing * 1.2) { owner[c] = best; parcels.get(best).add(c); }
        }
        // each parcel's kind: by a die and its place (near the town: allotments, orchards, glass; farther: fields and pastures)
        boolean barn = false;
        for (int k = 0; k < parcels.size(); k++) {
            List<Integer> p = parcels.get(k);
            if (p.size() < MIN_CELLS) continue;
            int near = Integer.MAX_VALUE;
            for (int c : p) near = Math.min(near, dist[c]);
            double roll = rng.nextDouble();
            int kind;
            if (roll < 0.18) kind = WILD;
            else if (!barn && p.size() >= 240 && roll < 0.45) kind = FARMSTEAD;
            else if (near < GAP + 6) kind = roll < 0.5 ? ALLOTMENT : roll < 0.75 ? ORCHARD : GLASS;
            else kind = roll < 0.6 ? ARABLE : roll < 0.85 ? PASTURE : ORCHARD;
            int[] box = box(p, n);
            if (kind == GLASS && (box[2] - box[0] < 9 || box[3] - box[1] < 9)) kind = ARABLE;
            if (kind == ORCHARD && CityNature.dry(climate)) kind = ARABLE;
            boolean ok = switch (kind) {
                case ARABLE -> arable(plan, u, p, owner, k, n, x0, z0, rng, hedge);
                case PASTURE -> pasture(plan, u, p, owner, k, n, x0, z0, rng);
                case ORCHARD -> orchard(plan, u, p, owner, k, n, x0, z0, rng, hedge, cold);
                case ALLOTMENT -> allotment(plan, u, p, owner, k, n, x0, z0, rng);
                case GLASS -> glass(plan, u, p, owner, k, n, x0, z0, box, rng);
                case FARMSTEAD -> farmstead(plan, u, p, owner, k, n, x0, z0, box, rng);
                default -> false;
            };
            if (!ok) continue;
            if (kind == FARMSTEAD) barn = true;
            count[kind]++;
            for (int c : p) plan.farm.add(CityPlan.cell(x0 + c / n, z0 + c % n));
        }
        return count;
    }

    static final int[][] FOUR = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** {i0, j0, i1, j1} of a parcel's cells (grid indices). */
    static int[] box(List<Integer> p, int n) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int c : p) { b[0] = Math.min(b[0], c / n); b[1] = Math.min(b[1], c % n); b[2] = Math.max(b[2], c / n); b[3] = Math.max(b[3], c % n); }
        return b;
    }

    /** A cell on the parcel's rim (a 4-neighbour outside it). */
    static boolean rim(int c, int[] owner, int k, int n) {
        int i = c / n, j = c % n;
        for (int[] d : FOUR) {
            int a = i + d[0], b = j + d[1];
            if (a < 0 || b < 0 || a >= n || b >= n || owner[a * n + b] != k) return true;
        }
        return false;
    }

    /** Clears the plants over a cell of ground at g (what grew there goes with the field). */
    static void clear(CityPlan plan, int x, int g, int z, int from) {
        for (int y = from; y <= g + 3; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, CityPlan.AIR);
    }

    /** Fields in strips: crops on hydrated farmland, a ditch every ninth row along the parcel's length, a hedge round it. */
    static boolean arable(CityPlan plan, CityTerrain u, List<Integer> p, int[] owner, int k, int n, int x0, int z0, Random rng, String hedge) {
        int[] b = box(p, n);
        boolean alongX = b[2] - b[0] >= b[3] - b[1];
        String crop = CROPS[rng.nextInt(CROPS.length)];
        int phase = rng.nextInt(9);
        for (int c : p) {
            int x = x0 + c / n, z = z0 + c % n, g = u.ground(x, z);
            if (rim(c, owner, k, n)) { hedge(plan, x, g, z, hedge); continue; }
            int row = Math.floorMod((alongX ? z : x) + phase, 9);
            if (row == 4 && contained(u, owner, k, c, n, x, z, g)) {
                plan.set(x, g, z, "minecraft:water[level=0]");
                clear(plan, x, g, z, g + 1);
            } else {
                plan.set(x, g, z, "minecraft:farmland[moisture=7]");
                plan.set(x, g + 1, z, crop);
                clear(plan, x, g, z, g + 2);
            }
        }
        return true;
    }

    /** A ditch's cell holds water: every neighbour in the parcel (not its rim's open edge) and no lower than it. */
    static boolean contained(CityTerrain u, int[] owner, int k, int c, int n, int x, int z, int g) {
        int i = c / n, j = c % n;
        for (int[] d : FOUR) {
            int a = i + d[0], bb = j + d[1];
            if (owner[a * n + bb] != k || u.ground(x + d[0], z + d[1]) < g) return false;
        }
        return true;
    }

    static void hedge(CityPlan plan, int x, int g, int z, String hedge) {
        plan.set(x, g + 1, z, hedge);
        clear(plan, x, g, z, g + 2);
    }

    /** A fenced pasture: its turf as it grows, a fence round it with a gate, a few hay bales. */
    static boolean pasture(CityPlan plan, CityTerrain u, List<Integer> p, int[] owner, int k, int n, int x0, int z0, Random rng) {
        boolean gate = false;
        for (int c : p) {
            int x = x0 + c / n, z = z0 + c % n, g = u.ground(x, z);
            if (rim(c, owner, k, n)) {
                if (!gate && rng.nextInt(12) == 0) { plan.set(x, g + 1, z, "minecraft:spruce_fence_gate[facing=north,in_wall=false,open=false,powered=false]"); gate = true; }
                else plan.set(x, g + 1, z, "minecraft:spruce_fence");
                clear(plan, x, g, z, g + 2);
            } else if (rng.nextInt(70) == 0) {
                plan.set(x, g + 1, z, "minecraft:hay_block[axis=y]");
                clear(plan, x, g, z, g + 2);
            } else clear(plan, x, g, z, g + 1);
        }
        return true;
    }

    /** Fruit trees in rows on the turf, a hedge round them. */
    static boolean orchard(CityPlan plan, CityTerrain u, List<Integer> p, int[] owner, int k, int n, int x0, int z0, Random rng, String hedge, boolean cold) {
        int ox = rng.nextInt(5), oz = rng.nextInt(5), kind = rng.nextBoolean() ? CityIdentity.SIERKERS : CityIdentity.LINDE;
        if (cold) kind = CityIdentity.LINDE;
        Set<Long> in = new HashSet<>();
        for (int c : p) if (!rim(c, owner, k, n)) in.add(CityPlan.cell(x0 + c / n, z0 + c % n));
        for (int c : p) {
            int x = x0 + c / n, z = z0 + c % n, g = u.ground(x, z);
            if (rim(c, owner, k, n)) { hedge(plan, x, g, z, hedge); continue; }
            clear(plan, x, g, z, g + 1);
        }
        for (int c : p) {
            int x = x0 + c / n, z = z0 + c % n, g = u.ground(x, z);
            if (rim(c, owner, k, n) || Math.floorMod(x + ox, 5) != 0 || Math.floorMod(z + oz, 5) != 0) continue;
            boolean room = true;
            for (int dx = -2; dx <= 2 && room; dx++) for (int dz = -2; dz <= 2 && room; dz++) room = in.contains(CityPlan.cell(x + dx, z + dz));
            if (room) CityTrees.tree(plan, x, g + 1, z, kind, in::contains);
        }
        return true;
    }

    /** Allotments: beds of vegetables 4 by 4, gravel paths between, a shed now and then, a fence round them. */
    static boolean allotment(CityPlan plan, CityTerrain u, List<Integer> p, int[] owner, int k, int n, int x0, int z0, Random rng) {
        int ox = rng.nextInt(5), oz = rng.nextInt(5);
        for (int c : p) {
            int x = x0 + c / n, z = z0 + c % n, g = u.ground(x, z);
            if (rim(c, owner, k, n)) { plan.set(x, g + 1, z, "minecraft:spruce_fence"); clear(plan, x, g, z, g + 2); continue; }
            int lx = Math.floorMod(x + ox, 5), lz = Math.floorMod(z + oz, 5);
            if (lx == 0 || lz == 0) { plan.set(x, g, z, "minecraft:gravel"); clear(plan, x, g, z, g + 1); continue; }
            long h = (Math.floorDiv(x + ox, 5) * 0x9E3779B97F4A7C15L) ^ (Math.floorDiv(z + oz, 5) * 0xC2B2AE3D27D4EB4FL);
            h ^= h >>> 29;
            int bed = (int) Math.floorMod(h, 7);
            if (bed == 6 && lx >= 2 && lx <= 3 && lz >= 2 && lz <= 3) {      // a shed
                plan.set(x, g + 1, z, "minecraft:spruce_planks");
                plan.set(x, g + 2, z, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
                clear(plan, x, g, z, g + 3);
                continue;
            }
            plan.set(x, g, z, "minecraft:farmland[moisture=7]");
            plan.set(x, g + 1, z, bed == 5 ? "minecraft:sweet_berry_bush[age=3]" : CROPS[bed % CROPS.length]);
            clear(plan, x, g, z, g + 2);
        }
        return true;
    }

    /** A glasshouse (kas) on the parcel's inner rectangle: a stone sill, glass walls, a saw-tooth glass roof, crops in it. */
    static boolean glass(CityPlan plan, CityTerrain u, List<Integer> p, int[] owner, int k, int n, int x0, int z0, int[] b, Random rng) {
        int[] r = inner(p, owner, k, n, b, 9, 9);
        if (r == null) return false;
        int floor = Integer.MIN_VALUE;
        for (int i = r[0]; i <= r[2]; i++) for (int j = r[1]; j <= r[3]; j++) floor = Math.max(floor, u.ground(x0 + i, z0 + j));
        String crop = CROPS[rng.nextInt(CROPS.length)];
        for (int c : p) {                                         // round it: the turf, cleared
            int x = x0 + c / n, z = z0 + c % n;
            clear(plan, x, u.ground(x, z), z, u.ground(x, z) + 1);
        }
        for (int i = r[0]; i <= r[2]; i++)
            for (int j = r[1]; j <= r[3]; j++) {
                int x = x0 + i, z = z0 + j, g = u.ground(x, z);
                for (int y = g + 1; y < floor; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                boolean wall = i == r[0] || i == r[2] || j == r[1] || j == r[3];
                if (wall) {
                    plan.set(x, floor, z, "minecraft:stone_bricks");
                    for (int y = floor + 1; y <= floor + 3; y++) plan.set(x, y, z, "minecraft:glass");
                } else {
                    plan.set(x, floor, z, "minecraft:farmland[moisture=7]");
                    plan.set(x, floor + 1, z, crop);
                    for (int y = floor + 2; y <= floor + 3; y++) plan.set(x, y, z, CityPlan.AIR);
                }
                plan.set(x, floor + 4, z, "minecraft:glass");                // the roof, a ridge every third row (Venlo)
                plan.set(x, floor + 5, z, Math.floorMod(i - r[0], 3) == 1 ? "minecraft:glass" : CityPlan.AIR);
            }
        int dx = (r[0] + r[2]) / 2;                              // a door at the middle of one end
        plan.set(x0 + dx, floor + 1, z0 + r[1], "minecraft:air");
        plan.set(x0 + dx, floor + 2, z0 + r[1], "minecraft:air");
        plan.set(x0 + dx, floor, z0 + r[1], "minecraft:stone_bricks");
        return true;
    }

    /**
     * A farmstead: a barn of oak planks on a stone footing with dark oak posts, a gable roof (its stairs rising to the ridge: on the
     * west slope they face east, on the east slope west), its doors at one end; a haystack on four posts beside it; the yard paved
     * in gravel.
     */
    static boolean farmstead(CityPlan plan, CityTerrain u, List<Integer> p, int[] owner, int k, int n, int x0, int z0, int[] b, Random rng) {
        int[] r = inner(p, owner, k, n, b, 9, 15);
        if (r == null) return false;
        // the barn 9 wide (x) and up to 15 long (z), the ridge along z
        int bi0 = r[0], bj0 = r[1], bi1 = r[0] + 8, bj1 = Math.min(r[3], r[1] + 14);
        int floor = Integer.MIN_VALUE;
        for (int i = bi0; i <= bi1; i++) for (int j = bj0; j <= bj1; j++) floor = Math.max(floor, u.ground(x0 + i, z0 + j));
        for (int c : p) {
            int x = x0 + c / n, z = z0 + c % n, g = u.ground(x, z);
            clear(plan, x, g, z, g + 1);
            if (!rim(c, owner, k, n) && rng.nextInt(3) == 0) plan.set(x, g, z, "minecraft:gravel");
        }
        for (int i = bi0; i <= bi1; i++)
            for (int j = bj0; j <= bj1; j++) {
                int x = x0 + i, z = z0 + j, g = u.ground(x, z);
                for (int y = g + 1; y < floor; y++) plan.set(x, y, z, "minecraft:cobblestone");
                plan.set(x, floor, z, "minecraft:cobblestone");
                boolean edgeX = i == bi0 || i == bi1, edgeZ = j == bj0 || j == bj1, corner = edgeX && edgeZ;
                for (int y = floor + 1; y <= floor + 4; y++) {
                    String block = corner ? "minecraft:dark_oak_log[axis=y]" : edgeX || edgeZ ? (y == floor + 1 ? "minecraft:cobblestone" : "minecraft:oak_planks") : CityPlan.AIR;
                    plan.set(x, y, z, block);
                }
                // the gable roof over the 9 columns: 4 steps up from each side, the ridge in the middle
                int fromWest = i - bi0, fromEast = bi1 - i;
                int step = Math.min(fromWest, fromEast);
                int y = floor + 5 + step;
                if (fromWest < fromEast) plan.set(x, y, z, "minecraft:dark_oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]");
                else if (fromEast < fromWest) plan.set(x, y, z, "minecraft:dark_oak_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]");
                else plan.set(x, y, z, "minecraft:dark_oak_slab[type=bottom,waterlogged=false]");
                if (edgeZ) for (int yy = floor + 5; yy < y; yy++) plan.set(x, yy, z, "minecraft:oak_planks");   // the gable ends closed
                else for (int yy = floor + 5; yy < y; yy++) plan.set(x, yy, z, CityPlan.AIR);
            }
        int mid = (bi0 + bi1) / 2;                               // the barn doors: 3 wide, 3 high, at the south end
        for (int i = mid - 1; i <= mid + 1; i++) for (int y = floor + 1; y <= floor + 3; y++) plan.set(x0 + i, y, z0 + bj1, CityPlan.AIR);
        // the haystack (hooiberg) beside it: four posts, hay, a little roof
        int hi = bi1 + 3, hj = bj0 + 2;
        if (hi + 3 <= r[2] + 4 && owner[(hi + 3) * n + hj + 3] == k && owner[hi * n + hj] == k) {
            int g = Integer.MIN_VALUE;
            for (int i = hi; i <= hi + 3; i++) for (int j = hj; j <= hj + 3; j++) g = Math.max(g, u.ground(x0 + i, z0 + j));
            for (int i = hi; i <= hi + 3; i++)
                for (int j = hj; j <= hj + 3; j++) {
                    int x = x0 + i, z = z0 + j;
                    for (int y = u.ground(x, z) + 1; y <= g; y++) plan.set(x, y, z, "minecraft:dirt");
                    boolean post = (i == hi || i == hi + 3) && (j == hj || j == hj + 3);
                    for (int y = g + 1; y <= g + 5; y++) plan.set(x, y, z, post ? "minecraft:spruce_fence" : y <= g + 3 && i > hi && i < hi + 3 && j > hj && j < hj + 3 ? "minecraft:hay_block[axis=y]" : CityPlan.AIR);
                    plan.set(x, g + 6, z, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
                }
        }
        return true;
    }

    /** The largest-ish rectangle at least w by d (or d by w... w along x, d along z) of the parcel's inner cells, or null. */
    static int[] inner(List<Integer> p, int[] owner, int k, int n, int[] b, int w, int d) {
        for (int i0 = b[0] + 1; i0 + w - 1 <= b[2] - 1; i0++)
            for (int j0 = b[1] + 1; j0 + d - 1 <= b[3] - 1; j0++) {
                boolean ok = true;
                for (int i = i0 - 1; i <= i0 + w && ok; i++)
                    for (int j = j0 - 1; j <= j0 + d && ok; j++) ok = owner[i * n + j] == k;
                if (ok) return new int[]{i0, j0, i0 + w - 1, j0 + d - 1};
            }
        return null;
    }
}
