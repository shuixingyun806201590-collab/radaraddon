package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntBinaryOperator;

/**
 * CITY-11 round 2 (user 11-03 "这个要塞城最好不要把城围起来 在城外的山上或者高处有个要塞建筑（差不多就是18世纪的遗址之类的就可以了）",
 * then "太小了点"): the ruin of an 18th-century star fort (a Dutch schans) on the high ground at a fortress town's edge, its streets
 * and houses kept away from it. A square of thick earthen ramparts faced with masonry 7 high, a pointed bastion at each corner,
 * 45 across from salient to salient, a dry ditch round it, all on the hill's own slope (never cut into it). Ruined: the revetment broken down in three breaches and worn down
 * elsewhere (a smooth noise), mossy and cracked, rubble at its foot and in the ditch, vines down it; inside a parade ground with
 * a powder magazine whose vault fell in at one end, a barracks standing roofless to its window heads and the footings of a second,
 * a well, trees grown up in the corners and the bastions, grass and ferns. One gate toward the town, half its outer arch fallen,
 * an earth causeway over the ditch.
 */
final class CityFort {
    private CityFort() {
    }

    /** Curtain half-length; a bastion's reach beyond the corner; its flanks' band; ditch width; the open ground round it. */
    static final int A = 14, S = 8, F = 8, DITCH = 3, MARGIN = 7, EXTENT = A + S;
    /** The ditch's depth; how far a column's level may lie from its ground (cut or filled). */
    static final int DEEP = 2, SHAVE = 2;
    /** The revetment's full height over the fort's level; the rampart's depth (revetment and earth bank) before the parade ground. */
    static final int WALL = 7, RAMPART = 5, INNER = A - RAMPART;
    /** Offsets from the middle: the star; the star and its ditch; with the open ground round them (all Chebyshev rings). */
    static final List<int[]> STAR = new ArrayList<>(), FOOT = new ArrayList<>(), ZONE = new ArrayList<>();

    static {
        int r = EXTENT + DITCH + MARGIN;
        for (int u = -r; u <= r; u++)
            for (int t = -r; t <= r; t++) {
                int d = ring(u, t, DITCH + MARGIN);
                if (d == 0) STAR.add(new int[]{u, t});
                if (d <= DITCH) FOOT.add(new int[]{u, t});
                if (d <= DITCH + MARGIN) ZONE.add(new int[]{u, t});
            }
    }

    /** Inside the star at (u, t) from the middle: the curtain square and the four bastions (their faces on the compass, a right-angled salient on each diagonal, flanks at 45 degrees back to the curtain). */
    static boolean in(int u, int t) {
        int au = Math.abs(u), at = Math.abs(t);
        if (au <= A && at <= A) return true;
        int du = au - A, dt = at - A;
        return du <= S && dt <= S && Math.abs(du - dt) <= F;
    }

    /** Chebyshev distance from (u, t) out to the star (0 inside it), up to {@code max} + 1. */
    private static int ring(int u, int t, int max) {
        for (int k = 0; k <= max; k++)
            for (int i = -k; i <= k; i++)
                for (int j = -k; j <= k; j++) if ((Math.abs(i) == k || Math.abs(j) == k) && in(u + i, t + j)) return k;
        return max + 1;
    }

    /** What was built: the star's columns, the ditch's, the column just beyond the causeway (where the path starts), the breaches. */
    static final class Built {
        final Set<Long> star = new HashSet<>(), ditch = new HashSet<>();
        final List<int[]> breaches = new ArrayList<>();
        /** The level of every column of the star and the ditch (the ground smoothed, within SHAVE of it). */
        final Map<Long, Integer> level = new HashMap<>();
        long gateOut;
        int whole, broken;
    }

    static double hash(long seed, int x, int y, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h ^= h >>> 33; h *= 0xFF51AFD7ED558CCDL; h ^= h >>> 33; h *= 0xC4CEB9FE1A85EC53L; h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Smooth value noise in [0, 1) on a grid of {@code cell}. */
    static double noise(long seed, int x, int z, int cell) {
        int gx = Math.floorDiv(x, cell), gz = Math.floorDiv(z, cell);
        double fx = (x - gx * cell) / (double) cell, fz = (z - gz * cell) / (double) cell;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = hash(seed, gx, 7, gz), b = hash(seed, gx + 1, 7, gz), c = hash(seed, gx, 7, gz + 1), d = hash(seed, gx + 1, 7, gz + 1);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    private static String pick(long seed, int x, int y, int z, String... ids) {
        return ids[(int) (hash(seed, x, y, z) * ids.length)];
    }

    private static final String[] MASONRY = {"minecraft:stone_bricks", "minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:stone_bricks", "minecraft:cobblestone"};
    private static final String[] RUBBLE = {"minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:gravel", "minecraft:stone_brick_slab[type=bottom]", "minecraft:mossy_stone_brick_slab[type=bottom]", "minecraft:cracked_stone_bricks"};
    private static final String[] DIRS = {"north", "east", "south", "west"};
    private static final int[][] STEP4 = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /**
     * Builds the ruin round (fx, fz), its gate on the side (nx, nz) (a compass unit toward the town). It follows the hill: each
     * column's level is the ground smoothed over 9 by 9, never more than {@link #SHAVE} from the ground itself (user 11-03 "这里
     * 不就暴露出暴力挖掘嵌入山体的问题了吗": levelled to one height the fort was dug into the hillside, a cut many blocks high).
     * {@code ground}: the terrain's top block at a column.
     */
    static Built build(CityPlan plan, int fx, int fz, int nx, int nz, IntBinaryOperator ground, long seed) {
        Built b = new Built();
        Map<Long, Integer> depth = new HashMap<>();                 // star columns: 1 the revetment, 2 to RAMPART the earth bank, then the parade ground
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (int[] o : STAR) b.star.add(CityPlan.cell(fx + o[0], fz + o[1]));
        for (long c : b.star) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean edge = false;
            for (int i = -1; i <= 1 && !edge; i++) for (int j = -1; j <= 1; j++) if (!b.star.contains(CityPlan.cell(x + i, z + j))) { edge = true; break; }
            if (edge) { depth.put(c, 1); q.add(c); }
        }
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), d = depth.get(c);
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) { long m = CityPlan.cell(x + i, z + j); if (b.star.contains(m) && !depth.containsKey(m)) { depth.put(m, d + 1); q.add(m); } }
        }
        // each column's level: the ground smoothed, within SHAVE of it
        int r0 = EXTENT + DITCH + 1 + 4, n = 2 * r0 + 1;
        int[] gr = new int[n * n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) gr[i * n + j] = ground.applyAsInt(fx - r0 + i, fz - r0 + j);
        for (int[] o : FOOT) {
            int i0 = o[0] + r0, j0 = o[1] + r0, g0 = gr[i0 * n + j0];
            long sum = 0;
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) sum += gr[(i0 + i) * n + j0 + j];
            int lv = (int) Math.round(sum / 81.0);
            b.level.put(CityPlan.cell(fx + o[0], fz + o[1]), Math.max(g0 - SHAVE, Math.min(g0 + SHAVE, lv)));
        }
        // the frame: un toward the gate (the town), ta along the gate's face
        int ax = -nz, az = nx;
        // three breaches where the revetment came down (20 and more apart, none by the gate), the noise wearing it down elsewhere
        List<long[]> rank = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : depth.entrySet()) if (e.getValue() == 1) rank.add(new long[]{e.getKey(), (long) (hash(seed, CityPlan.cellX(e.getKey()), 40, CityPlan.cellZ(e.getKey())) * 1e15)});
        rank.sort((p, q2) -> Long.compare(p[1], q2[1]));
        for (long[] r : rank) {
            int x = CityPlan.cellX(r[0]), z = CityPlan.cellZ(r[0]), un = (x - fx) * nx + (z - fz) * nz, ta = (x - fx) * ax + (z - fz) * az;
            if (un >= A - RAMPART && Math.abs(ta) <= 8) continue;
            boolean apart = true;
            for (int[] o : b.breaches) if (Math.hypot(o[0] - x, o[1] - z) < 20) apart = false;
            if (apart) b.breaches.add(new int[]{x, z});
            if (b.breaches.size() == 3) break;
        }
        // the ditch: DEEP below the ground (or the column's level, the lower), rubble fallen in; the causeway before the gate at its level
        for (int[] o : FOOT) {
            if (in(o[0], o[1])) continue;
            int x = fx + o[0], z = fz + o[1], g0 = ground.applyAsInt(x, z), un = o[0] * nx + o[1] * nz, ta = o[0] * ax + o[1] * az;
            long c = CityPlan.cell(x, z);
            int lv = b.level.get(c);
            b.ditch.add(c);
            if (Math.abs(ta) <= 1 && un > A) {                          // the causeway
                for (int y = g0 + 1; y < lv; y++) plan.set(x, y, z, "minecraft:dirt");
                plan.set(x, lv, z, ta == 0 ? "minecraft:dirt_path" : pick(seed, x, lv, z, "minecraft:coarse_dirt", "minecraft:gravel", "minecraft:dirt_path"));
                for (int y = lv + 1; y <= Math.max(g0, lv) + 3; y++) plan.set(x, y, z, CityPlan.AIR);
                if (un == A + DITCH && ta == 0) b.gateOut = CityPlan.cell(x + nx, z + nz);
                continue;
            }
            int bottom = Math.min(g0, lv) - DEEP;
            plan.set(x, bottom, z, hash(seed, x, 1, z) < 0.25 ? "minecraft:coarse_dirt" : "minecraft:grass_block[snowy=false]");
            for (int y = bottom + 1; y <= Math.max(g0, lv) + 3; y++) plan.set(x, y, z, CityPlan.AIR);
            double r = hash(seed, x, 2, z);
            if (r < 0.12) plan.set(x, bottom + 1, z, pick(seed, x, 3, z, RUBBLE));
            else if (r < 0.40) plan.set(x, bottom + 1, z, "minecraft:grass");
            else if (r < 0.46) plan.set(x, bottom + 1, z, "minecraft:fern");
        }
        // the star on its levels; the revetment broken, the earth bank behind it following it down; inside, the parade ground
        for (long c : b.star) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), g0 = ground.applyAsInt(x, z), d = depth.get(c), lv = b.level.get(c);
            int u = x - fx, t = z - fz, un = u * nx + t * nz, ta = u * ax + t * az;
            for (int y = g0 + 1; y < lv; y++) plan.set(x, y, z, "minecraft:dirt");
            for (int y = lv + 1; y <= Math.max(g0, lv) + WALL + 1; y++) plan.set(x, y, z, CityPlan.AIR);
            int hRev = height(seed, x, z);
            for (int[] o : b.breaches) hRev = Math.min(hRev, (int) (Math.hypot(o[0] - x, o[1] - z) / 1.1));
            boolean gate = Math.abs(ta) <= 1 && un > A - RAMPART && un <= A, pier = Math.abs(ta) == 2 && un > A - RAMPART && un <= A;
            if (gate) {                                                // the passage through the rampart; a lintel inside, half of one outside
                plan.set(x, lv, z, ta == 0 ? "minecraft:dirt_path" : pick(seed, x, lv, z, "minecraft:gravel", "minecraft:coarse_dirt"));
                if (un == A - RAMPART + 1) { plan.set(x, lv + 6, z, "minecraft:stone_bricks"); plan.set(x, lv + 7, z, "minecraft:stone_bricks"); }
                if (un == A && ta <= 0) plan.set(x, lv + 6, z, ta == 0 ? "minecraft:stone_brick_slab[type=top]" : "minecraft:mossy_stone_bricks");
                continue;
            }
            if (pier) {                                                // the gate's piers, standing
                for (int y = Math.min(g0, lv) - 1; y <= lv + WALL; y++) plan.set(x, y, z, pick(seed, x, y, z, MASONRY));
                plan.set(x, lv + WALL + 1, z, un == A ? "minecraft:stone_brick_slab[type=bottom]" : "minecraft:stone_bricks");
                continue;
            }
            if (d == 1) {
                for (int y = Math.min(g0, lv) - 1; y <= lv + hRev; y++) plan.set(x, y, z, pick(seed, x, y, z, MASONRY));
                if (hRev >= WALL - 2) b.whole++;
                if (hRev <= 1) b.broken++;
                if (hRev == WALL && hash(seed, x, 4, z) < 0.3) plan.set(x, lv + WALL, z, "minecraft:stone_brick_slab[type=bottom]");
                if (hRev <= 1 && hash(seed, x, 5, z) < 0.6) plan.set(x, lv + hRev + 1, z, pick(seed, x, 6, z, RUBBLE));
                // vines down the outer face
                for (int k = 0; k < 4 && hRev >= 3; k++) {
                    int ox = x + STEP4[k][0], oz = z + STEP4[k][1];
                    if (b.star.contains(CityPlan.cell(ox, oz)) || hash(seed, ox, 8 + k, oz) > 0.2) continue;
                    int len = 1 + (int) (hash(seed, ox, 12 + k, oz) * 4);
                    for (int y = lv + hRev; y > lv + hRev - len; y--) plan.set(ox, y, oz, "minecraft:vine[" + DIRS[(k + 2) % 4] + "=true]");
                }
                continue;
            }
            // the earth bank: a walk 2 wide just under the parapet, then its slope down to the parade ground
            int bank = d <= 3 ? Math.min(WALL - 1, hRev - 1) : d <= RAMPART ? Math.min((RAMPART + 1 - d) * 2, hRev - 1 - (d - 3) * 2) : 0;
            bank = Math.max(0, bank);
            for (int y = lv; y < lv + bank; y++) plan.set(x, y, z, "minecraft:dirt");
            int top = lv + bank;
            double r = hash(seed, x, 9, z);
            plan.set(x, top, z, d > RAMPART && r > 0.88 ? "minecraft:coarse_dirt" : "minecraft:grass_block[snowy=false]");
            if (r < 0.28) plan.set(x, top + 1, z, "minecraft:grass");
            else if (r < 0.35) plan.set(x, top + 1, z, "minecraft:fern");
            else if (r < 0.37) plan.set(x, top + 1, z, r < 0.36 ? "minecraft:poppy" : "minecraft:dandelion");
            else if (d > RAMPART && r < 0.40) plan.set(x, top + 1, z, pick(seed, x, 10, z, RUBBLE));
        }
        interior(plan, fx, fz, nx, nz, ax, az, depth, b.level, seed);
        return b;
    }

    /** The revetment's height over the fort's level at a column: WALL where it stands, down to nothing in a breach. */
    static int height(long seed, int x, int z) {
        double n = 0.65 * noise(seed, x, z, 7) + 0.35 * noise(seed ^ 0x5DEECE66DL, x, z, 3);
        return Math.max(0, Math.min(WALL, WALL - (int) Math.round((n - 0.45) * 22)));
    }

    /** At (un, ta) in the frame (un toward the gate). */
    private static void at(CityPlan plan, int fx, int fz, int nx, int nz, int ax, int az, int un, int ta, int y, String id) {
        plan.set(fx + un * nx + ta * ax, y, fz + un * nz + ta * az, id);
    }

    private static int cx(int fx, int nx, int ax, int un, int ta) {
        return fx + un * nx + ta * ax;
    }

    private static int lv(Map<Long, Integer> level, int fx, int fz, int nx, int nz, int ax, int az, int un, int ta) {
        return level.get(CityPlan.cell(cx(fx, nx, ax, un, ta), cx(fz, nz, az, un, ta)));
    }

    private static void interior(CityPlan plan, int fx, int fz, int nx, int nz, int ax, int az, Map<Long, Integer> depth, Map<Long, Integer> level, long seed) {
        int in = INNER;                                                // the parade ground: |un|, |ta| <= in
        // the powder magazine at the back: brick, 6 by 9, walls 5 high under a barrel vault; its end toward ta + fallen in. Its floor
        // SHAVE under its footprint's highest level (cut no deeper), a stone footing under it where the ground falls away.
        int mb = Integer.MIN_VALUE;
        for (int un = -in; un <= -in + 5; un++) for (int ta = -4; ta <= 4; ta++) mb = Math.max(mb, lv(level, fx, fz, nx, nz, ax, az, un, ta));
        mb -= SHAVE;
        for (int un = -in; un <= -in + 5; un++)
            for (int ta = -4; ta <= 4; ta++) {
                boolean wall = un == -in || un == -in + 5 || Math.abs(ta) == 4, fallen = ta >= 2;
                int x = cx(fx, nx, ax, un, ta), z = cx(fz, nz, az, un, ta), l0 = level.get(CityPlan.cell(x, z));
                for (int y = mb + 1; y <= mb + 8; y++) plan.set(x, y, z, CityPlan.AIR);
                for (int y = l0; y < mb; y++) plan.set(x, y, z, pick(seed, x, y, z, MASONRY));
                plan.set(x, mb, z, "minecraft:bricks");
                if (wall) {
                    int top = fallen ? mb + 1 + (int) (hash(seed, x, 20, z) * 3) : mb + 5;
                    for (int y = mb + 1; y <= top; y++) plan.set(x, y, z, hash(seed, x, y, z) < 0.15 ? "minecraft:mossy_stone_bricks" : "minecraft:bricks");
                } else if (fallen && hash(seed, x, 21, z) < 0.5) plan.set(x, mb + 1, z, pick(seed, x, 22, z, "minecraft:bricks", "minecraft:brick_slab[type=bottom]", "minecraft:gravel"));
                if (!fallen) {
                    int k = Math.min(un - (-in), -in + 5 - un);                  // 0 at the long walls, 2 at the crown
                    plan.set(x, mb + 6, z, k == 0 ? "minecraft:brick_slab[type=bottom]" : "minecraft:bricks");
                    if (k >= 1) plan.set(x, mb + 7, z, k == 1 ? "minecraft:brick_slab[type=bottom]" : "minecraft:bricks");
                    if (k >= 2) plan.set(x, mb + 8, z, "minecraft:brick_slab[type=bottom]");
                }
            }
        for (int y = mb + 1; y <= mb + 3; y++) at(plan, fx, fz, nx, nz, ax, az, -in + 5, 0, y, CityPlan.AIR);   // its doorway, the door long gone
        // the barracks: one standing roofless to its window heads on one side, the footings of another on the other side (on the ground's levels)
        int side = hash(seed, fx, 23, fz) < 0.5 ? 1 : -1;
        for (int s = -1; s <= 1; s += 2) {
            boolean standing = s == side;
            for (int un = -2; un <= in - 1; un++)
                for (int k = in - 4; k <= in - 1; k++) {
                    if (un != -2 && un != in - 1 && k != in - 4 && k != in - 1) continue;
                    int ta = s * k, x = cx(fx, nx, ax, un, ta), z = cx(fz, nz, az, un, ta), l0 = level.get(CityPlan.cell(x, z));
                    double r = hash(seed, x, 24, z);
                    int top = standing ? l0 + 4 - (int) Math.round(noise(seed ^ 0x2545F491L, x, z, 4) * 4 * 0.9)   // broken down along its length
                            : r < 0.25 ? l0 : l0 + 1 + (r > 0.7 ? 1 : 0);                                          // footings, gaps
                    for (int y = l0 + 1; y <= top; y++) {
                        boolean window = standing && (y == l0 + 2 || y == l0 + 3) && (k == in - 4 || k == in - 1) && Math.floorMod(un, 3) == 1,
                                door = standing && k == in - 4 && un == 3 && y <= l0 + 3;            // its door on the parade ground
                        plan.set(x, y, z, window || door ? CityPlan.AIR : y == l0 + 1 ? pick(seed, x, y, z, "minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:stone_bricks") : hash(seed, x, y, z) < 0.2 ? "minecraft:mossy_stone_bricks" : "minecraft:bricks");
                    }
                }
            int cu = standing ? -2 : in - 1, ch = standing ? 7 : 4, cl = lv(level, fx, fz, nx, nz, ax, az, cu, s * (in - 2));   // a gable chimney
            for (int y = cl + 1; y <= cl + ch; y++) at(plan, fx, fz, nx, nz, ax, az, cu, s * (in - 2), y, y == cl + ch ? "minecraft:brick_wall" : "minecraft:bricks");
        }
        // the well, its shaft open
        int wl = lv(level, fx, fz, nx, nz, ax, az, 2, -side * 3);
        for (int i = -1; i <= 1; i++)
            for (int j = -1; j <= 1; j++) {
                int un = 2 + i, ta = -side * 3 + j;
                if (i == 0 && j == 0) { for (int y = wl - 3; y <= wl + 1; y++) at(plan, fx, fz, nx, nz, ax, az, un, ta, y, y == wl - 3 ? "minecraft:gravel" : CityPlan.AIR); continue; }
                int l0 = lv(level, fx, fz, nx, nz, ax, az, un, ta);
                at(plan, fx, fz, nx, nz, ax, az, un, ta, l0 + 1, (i + j) % 2 == 0 ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone_wall");
                at(plan, fx, fz, nx, nz, ax, az, un, ta, l0 + 2, CityPlan.AIR);
            }
        // trees grown up in the back corners and in the bastions' gorges, on the grass where it lies
        int[][] spots = {{-in + 1, in - 1}, {-in + 1, -in + 1}, {-(A + 3), A + 3}, {-(A + 3), -(A + 3)}, {A + 3, A + 3}, {A + 3, -(A + 3)}};
        for (int[] sp : spots) {
            int x = cx(fx, nx, ax, sp[0], sp[1]), z = cx(fz, nz, az, sp[0], sp[1]);
            int d = depth.getOrDefault(CityPlan.cell(x, z), 0);
            if (d < 4 || hash(seed, x, 29, z) < 0.25) continue;
            int base = Integer.MIN_VALUE, l0 = level.get(CityPlan.cell(x, z));
            for (int y = l0 + WALL; y >= l0 && base == Integer.MIN_VALUE; y--) if ((plan.get(x, y, z) + "").contains("grass_block")) base = y;
            if (base == Integer.MIN_VALUE) continue;
            boolean birch = hash(seed, x, 30, z) < 0.4;
            int trunk = 4 + (int) (hash(seed, x, 31, z) * 3);
            for (int y = base + 1; y <= base + trunk; y++) plan.set(x, y, z, birch ? "minecraft:birch_log[axis=y]" : "minecraft:oak_log[axis=y]");
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    for (int dy = trunk - 2; dy <= trunk + 2; dy++) {
                        int d2 = dx * dx + dz * dz + (dy - trunk) * (dy - trunk);
                        if (d2 > 5 || (dx == 0 && dz == 0 && dy <= trunk)) continue;
                        String cur = plan.get(x + dx, base + 1 + dy, z + dz);
                        if (cur == null || CityPlan.AIR.equals(cur) || cur.equals("minecraft:grass") || cur.equals("minecraft:fern"))
                            plan.set(x + dx, base + 1 + dy, z + dz, birch ? "minecraft:birch_leaves[distance=1,persistent=true]" : "minecraft:oak_leaves[distance=1,persistent=true]");
                    }
        }
    }
}
