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
 * CITY-15 (user 11-03: "建筑物内内饰缺少和单一 有些结构都有点问题 楼梯卡墙或者门后就是堵墙"): the inside of a town's houses.
 * <ul>
 * <li>{@link #turned}: a house turned to its street (CityAngled) was an empty shell - plank floors at each storey, no way up, no
 *     furniture. It gets a straight flight per storey, stacked one over another along a wall (a stairwell cut in each floor, the
 *     foot and the landing inside the house), and furniture by storey: the shop, the store or the living room and kitchen on the
 *     ground floor, bedrooms and a study above - set along the walls, never in a doorway, at a stair's foot or landing or under
 *     the climber's head, never two high before a window, and only where the door and every stair stay reachable on the floor.</li>
 * <li>{@link #backDoors}: a door with a wall (or anything solid) right on one side of it - a lot cut back to fit its block puts
 *     its back door against the next lot's wall - is walled up; a street door never is (the checks keep those on the street).</li>
 * </ul>
 * The template houses (CityTemplates) are furnished by their generator (tools/ai/city_kit.py with tools/ai/city_interior.py).
 */
public final class CityInteriors {
    private CityInteriors() {}

    static final int[][] STEP = CityAngled.STEP;
    static final String[] DIRS = CityAngled.DIRS;
    static final String[] COLOURS = {"red", "white", "blue", "green", "yellow", "light_blue", "brown", "cyan", "orange", "gray", "lime", "pink", "purple"};
    static final String[] POTS = {"potted_red_tulip", "potted_fern", "potted_azalea_bush", "potted_poppy", "potted_cornflower", "potted_white_tulip", "potted_cactus", "potted_bamboo"};

    static boolean open(String b) {
        if (b == null || b.equals(CityPlan.AIR)) return true;
        int i = b.indexOf('[');
        String id = i < 0 ? b : b.substring(0, i);
        if (id.endsWith("_carpet") || id.endsWith("_door") || id.endsWith("torch") || id.endsWith("_pressure_plate") || (id.endsWith("lantern") && b.contains("hanging=true"))) return true;
        // CITY-20: what a foot goes through as the checks count it - crops in a garden, flowers, grass (a back door over a
        // vegetable bed two below its threshold was left open: the wheat stood for ground)
        return id.endsWith("wheat") || id.endsWith("carrots") || id.endsWith("potatoes") || id.endsWith("beetroots") || id.endsWith("sapling")
                || id.equals("minecraft:grass") || id.endsWith("fern") || id.endsWith("vine") || id.endsWith("ladder") || id.endsWith("_sign") || id.endsWith("_banner")
                || id.endsWith("_button") || id.endsWith("lever") || id.contains("rail") || id.endsWith("dandelion") || id.endsWith("poppy") || id.endsWith("orchid")
                || id.endsWith("allium") || id.endsWith("azure_bluet") || (id.endsWith("tulip") && !id.contains("potted")) || id.endsWith("oxeye_daisy") || id.endsWith("cornflower")
                || id.endsWith("lily_of_the_valley");
    }

    static boolean solid(String b) {
        return b != null && !b.equals(CityPlan.AIR) && !open(b);
    }

    /** The stairs, rooms and furniture of a turned house built by CityAngled.build on {@code cells} (its floor block at floor - 1). */
    static void turned(CityPlan plan, Set<Long> cells, int floor, int facing, int doorX, int doorZ, CityAngled.Design dz) {
        Set<Long> inside = new HashSet<>();
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean in = true;
            for (int[] d : STEP) if (!cells.contains(CityPlan.cell(x + d[0], z + d[1]))) in = false;
            if (in) inside.add(c);
        }
        Random r = new Random(((long) doorX * 73856093L) ^ ((long) doorZ * 19349663L) ^ ((long) floor * 83492791L) ^ dz.name().hashCode());
        int storeys = dz.floors;
        List<Integer> levels = new ArrayList<>();              // walking levels above the floor: 0, 5, 9, ...
        levels.add(0);
        for (int k = 1; k < storeys; k++) levels.add(4 * k + 1);
        long doorIn = CityPlan.cell(doorX - STEP[facing][0], doorZ - STEP[facing][1]);
        // the stair run: approach, five stairs, landing, all inside, along a wall, away from the door
        int[] run = storeys > 1 ? run(inside, cells, doorIn, r) : null;
        Map<Integer, Set<Long>> keep = new HashMap<>(), keys = new HashMap<>();
        for (int lv : levels) { keep.put(lv, new HashSet<>()); keys.put(lv, new HashSet<>()); }
        keep.get(0).add(doorIn);
        keys.get(0).add(doorIn);
        int[] dIn = STEP[(facing + 2) % 4];
        keep.get(0).add(CityPlan.cell(doorX + 2 * dIn[0], doorZ + 2 * dIn[1]));
        if (run != null) {
            int sx = run[0], sz = run[1], d = run[2];
            String stair = "minecraft:" + CityAngled.WOODS[dz.wood] + "_stairs[facing=" + DIRS[d] + ",half=bottom,shape=straight,waterlogged=false]";
            for (int k = 0; k + 1 < levels.size(); k++) {
                int a = levels.get(k), b = levels.get(k + 1), rise = b - a;
                for (int i = 0; i < rise; i++) {
                    int x = sx + STEP[d][0] * i, z = sz + STEP[d][1] * i;
                    plan.set(x, floor + a + i, z, stair);
                    if (i < rise - 1) plan.set(x, floor + b - 1, z, CityPlan.AIR);   // the stairwell in the floor above
                    keep.get(a).add(CityPlan.cell(x, z));
                    keep.get(b).add(CityPlan.cell(x, z));                           // over the flight coming up: the climber's head
                }
                long foot = CityPlan.cell(sx - STEP[d][0], sz - STEP[d][1]), land = CityPlan.cell(sx + STEP[d][0] * rise, sz + STEP[d][1] * rise);
                keep.get(a).add(foot);
                keys.get(a).add(foot);
                keep.get(b).add(land);
                keys.get(b).add(land);
                for (int[] q : STEP) keep.get(b).add(CityPlan.cell(CityPlan.cellX(land) + q[0], CityPlan.cellZ(land) + q[1]));
            }
        }
        // furniture, storey by storey
        for (int k = 0; k < levels.size(); k++) {
            int lv = levels.get(k), fh = k == 0 ? 5 : 4;
            String role = k == 0 ? (dz.ground == CityAngled.SHOP ? "shop" : dz.ground == CityAngled.LOADING ? "store" : "living") : k % 2 == 1 ? "bed" : "study";
            furnish(plan, inside, floor + lv, fh, role, keep.get(lv), keys.get(lv), dz.wood, r);
        }
    }

    /** {start x, start z, direction}: five stairs in a line inside, the cell before and the one after inside too; against a wall, far from the door. */
    static int[] run(Set<Long> inside, Set<Long> cells, long doorIn, Random r) {
        int[] best = null;
        double bs = -1;
        List<Long> order = new ArrayList<>(inside);
        java.util.Collections.sort(order);
        for (long c : order) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int d = 0; d < 4; d++) {
                boolean ok = true;
                int wall = 0;
                for (int i = -1; i <= 5 && ok; i++) {
                    int qx = x + STEP[d][0] * i, qz = z + STEP[d][1] * i;
                    long q = CityPlan.cell(qx, qz);
                    if (!inside.contains(q) || q == doorIn) ok = false;
                    if (i >= 0 && i < 5) {
                        int[] side = STEP[(d + 1) % 4];
                        if (!inside.contains(CityPlan.cell(qx + side[0], qz + side[1])) || !inside.contains(CityPlan.cell(qx - side[0], qz - side[1]))) wall++;
                    }
                }
                if (!ok) continue;
                double dd = Math.hypot(x - CityPlan.cellX(doorIn), z - CityPlan.cellZ(doorIn));
                double score = wall * 10 + dd;
                if (score > bs) { bs = score; best = new int[]{x, z, d}; }
            }
        }
        return best;
    }

    /** Furniture along the walls of one storey (walking level y), the role's pieces in turn, keeping doors and stairs reachable. */
    static void furnish(CityPlan plan, Set<Long> inside, int y, int fh, String role, Set<Long> keep, Set<Long> keys, int woodIx, Random r) {
        String wood = CityAngled.WOODS[woodIx];
        Set<Long> free = new HashSet<>();
        for (long c : inside) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!keep.contains(c) && CityPlan.AIR.equals(plan.get(x, y, z)) && CityPlan.AIR.equals(plan.get(x, y + 1, z)) && solid(plan.get(x, y - 1, z))) free.add(c);
        }
        int budget = Math.max(2, (int) (free.size() * (role.equals("store") ? 0.4 : 0.3))), used = 0;
        List<String> pool = pool(role, wood, r);
        List<long[]> walls = new ArrayList<>();                // {cell, wall direction}
        List<Long> sorted = new ArrayList<>(free);
        java.util.Collections.sort(sorted);
        for (long c : sorted) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int d = 0; d < 4; d++) {
                String w = plan.get(x + STEP[d][0], y, z + STEP[d][1]);
                if (solid(w) && !w.contains("_stairs") && !w.contains("_door")) walls.add(new long[]{c, d});
            }
        }
        java.util.Collections.shuffle(walls, r);
        for (String piece : pool) {
            if (used >= budget) break;
            for (long[] wcell : walls) {
                long c = wcell[0];
                int d = (int) wcell[1], x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                Map<Long, String> put = piece(piece, x, y, z, d, wood, r);
                if (put == null) continue;
                boolean ok = true, high = false;
                for (Map.Entry<Long, String> e : put.entrySet()) {
                    long k = e.getKey();
                    int px = (int) (k >> 40), py = (int) ((k >> 20) & 0xfffff) - 0x80000, pz = (int) (k & 0xfffff) - 0x80000;
                    if (py == y && !free.contains(CityPlan.cell(px, pz))) ok = false;
                    if (py != y && !CityPlan.AIR.equals(plan.get(px, py, pz))) ok = false;
                    if (py == y + 1 && (px == x && pz == z) && !piece.startsWith("low")) high = true;
                }
                String behind = plan.get(x + STEP[d][0], y + 1, z + STEP[d][1]);
                if (!ok || (high && behind != null && behind.contains("glass"))) continue;
                Map<Long, String> old = new HashMap<>();
                for (Map.Entry<Long, String> e : put.entrySet()) { long k = e.getKey(); int px = (int) (k >> 40), py = (int) ((k >> 20) & 0xfffff) - 0x80000, pz = (int) (k & 0xfffff) - 0x80000; old.put(k, plan.get(px, py, pz)); plan.set(px, py, pz, e.getValue()); }
                if (!reached(plan, inside, y, keys)) {
                    for (Map.Entry<Long, String> e : old.entrySet()) { long k = e.getKey(); plan.set((int) (k >> 40), (int) ((k >> 20) & 0xfffff) - 0x80000, (int) (k & 0xfffff) - 0x80000, e.getValue()); }
                    continue;
                }
                for (long k : put.keySet()) { int py = (int) ((k >> 20) & 0xfffff) - 0x80000; if (py == y) { long cc = CityPlan.cell((int) (k >> 40), (int) (k & 0xfffff) - 0x80000); free.remove(cc); used++; } }
                break;
            }
        }
        // a rug in the middle, a lantern under the ceiling
        if (!role.equals("store") && !free.isEmpty()) {
            long mid = free.stream().min(java.util.Comparator.comparingDouble(c -> centre(inside, c))).get();
            String rug = "minecraft:" + COLOURS[r.nextInt(COLOURS.length)] + "_carpet";
            for (long c : free) if (Math.abs(CityPlan.cellX(c) - CityPlan.cellX(mid)) <= 1 && Math.abs(CityPlan.cellZ(c) - CityPlan.cellZ(mid)) <= 1) plan.set(CityPlan.cellX(c), y, CityPlan.cellZ(c), rug);
            int lx = CityPlan.cellX(mid), lz = CityPlan.cellZ(mid);
            if (CityPlan.AIR.equals(plan.get(lx, y + fh - 2, lz)) && solid(plan.get(lx, y + fh - 1, lz))) plan.set(lx, y + fh - 2, lz, "minecraft:lantern[hanging=true,waterlogged=false]");
        }
    }

    /** Something to stand on at (x, y, z): a plan block, or the ground where the plan has nothing. */
    static boolean under(CityPlan plan, java.util.function.IntBinaryOperator ground, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b == null) return y <= ground.applyAsInt(x, z);
        return solid(b) || b.contains("_slab[") || b.contains("_stairs[");
    }

    static double centre(Set<Long> inside, long c) {
        double sx = 0, sz = 0;
        for (long q : inside) { sx += CityPlan.cellX(q); sz += CityPlan.cellZ(q); }
        return Math.hypot(CityPlan.cellX(c) - sx / inside.size(), CityPlan.cellZ(c) - sz / inside.size());
    }

    /** Every key cell of the storey is reached from the first over cells a player can stand in. */
    static boolean reached(CityPlan plan, Set<Long> inside, int y, Set<Long> keys) {
        if (keys.size() < 2) return true;
        List<Long> ks = new ArrayList<>(keys);
        java.util.Collections.sort(ks);
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        seen.add(ks.get(0));
        q.add(ks.get(0));
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : STEP) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                if (!inside.contains(m) || seen.contains(m)) continue;
                int mx = x + d[0], mz = z + d[1];
                if (!open(plan.get(mx, y, mz)) || !open(plan.get(mx, y + 1, mz))) continue;
                seen.add(m);
                q.add(m);
            }
        }
        return seen.containsAll(keys);
    }

    static long key(int x, int y, int z) {
        return ((long) x << 40) | ((long) ((y + 0x80000) & 0xfffff) << 20) | ((z + 0x80000) & 0xfffff);
    }

    /** The order pieces are tried in for a role (each name once per try; repeats give more of a kind). */
    static List<String> pool(String role, String wood, Random r) {
        List<String> out = new ArrayList<>();
        switch (role) {
            case "shop": out.addAll(List.of("counter", "shelf", "lowcrate", "shelf", "lowpot", "lowcrate", "shelf", "lowpot")); break;
            case "store": for (int i = 0; i < 12; i++) out.add(r.nextBoolean() ? "crate" : "lowcrate"); break;
            case "living": out.addAll(List.of(r.nextBoolean() ? "fire" : "sofa", "table", "shelf", "lowstove", "lowsink", "sofa", "lowpot", "shelf", "lowcabinet")); break;
            case "bed": out.addAll(List.of("bed", "wardrobe", "lownight", "desk", "lowchest", "shelf", "lowpot")); break;
            default: out.addAll(List.of("desk", "shelf", "shelf", "lowarmchair", "lowpot", "lowlectern")); break;
        }
        return out;
    }

    /** One piece set against the wall in direction d of (x, z) at walking level y; null if it has no shape there. */
    static Map<Long, String> piece(String name, int x, int y, int z, int d, String wood, Random r) {
        Map<Long, String> m = new HashMap<>();
        int ox = -STEP[d][0], oz = -STEP[d][1];                  // out into the room
        int[] lat = STEP[(d + 1) % 4];
        String out = DIRS[(d + 2) % 4], toWall = DIRS[d];
        String st = "minecraft:" + wood + "_stairs[facing=%s,half=bottom,shape=straight,waterlogged=false]";
        switch (name) {
            case "counter":
                for (int i = 0; i < 3; i++) m.put(key(x + lat[0] * i, y, z + lat[1] * i), i == 1 ? "minecraft:barrel[facing=up,open=false]" : "minecraft:" + wood + "_slab[type=top,waterlogged=false]");
                m.put(key(x, y + 1, z), "minecraft:" + POTS[r.nextInt(POTS.length)]);
                return m;
            case "shelf": m.put(key(x, y, z), "minecraft:bookshelf"); m.put(key(x, y + 1, z), r.nextBoolean() ? "minecraft:bookshelf" : "minecraft:chiseled_bookshelf[facing=" + out + ",slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=true,slot_4_occupied=false,slot_5_occupied=true]"); return m;
            case "crate": m.put(key(x, y, z), "minecraft:barrel[facing=up,open=false]"); m.put(key(x, y + 1, z), r.nextBoolean() ? "minecraft:barrel[facing=up,open=false]" : "minecraft:hay_block[axis=y]"); return m;
            case "lowcrate": m.put(key(x, y, z), r.nextBoolean() ? "minecraft:barrel[facing=up,open=false]" : r.nextBoolean() ? "minecraft:chest[facing=" + out + ",type=single,waterlogged=false]" : "minecraft:composter[level=0]"); return m;
            case "lowpot": m.put(key(x, y, z), "minecraft:" + POTS[r.nextInt(POTS.length)]); return m;
            case "fire":
                m.put(key(x, y, z), "minecraft:bricks"); m.put(key(x, y + 1, z), "minecraft:bricks");
                m.put(key(x + lat[0], y, z + lat[1]), "minecraft:campfire[facing=" + out + ",lit=false,signal_fire=false,waterlogged=false]"); m.put(key(x + lat[0], y + 1, z + lat[1]), "minecraft:bricks");
                m.put(key(x + 2 * lat[0], y, z + 2 * lat[1]), "minecraft:bricks"); m.put(key(x + 2 * lat[0], y + 1, z + 2 * lat[1]), "minecraft:bricks");
                return m;
            case "sofa": for (int i = 0; i < 2; i++) m.put(key(x + lat[0] * i, y, z + lat[1] * i), String.format(st, toWall)); return m;
            case "table": {
                int tx = x + ox, tz = z + oz;
                m.put(key(tx, y, tz), "minecraft:" + wood + "_fence[east=false,north=false,south=false,waterlogged=false,west=false]");
                m.put(key(tx, y + 1, tz), r.nextBoolean() ? "minecraft:" + COLOURS[r.nextInt(COLOURS.length)] + "_carpet" : "minecraft:candle[candles=3,lit=false,waterlogged=false]");
                m.put(key(tx + lat[0], y, tz + lat[1]), String.format(st, DIRS[(d + 1) % 4]));
                m.put(key(tx - lat[0], y, tz - lat[1]), String.format(st, DIRS[(d + 3) % 4]));
                return m;
            }
            case "lowstove": m.put(key(x, y, z), "minecraft:" + (r.nextBoolean() ? "smoker" : "furnace") + "[facing=" + out + ",lit=false]"); return m;
            case "lowsink": m.put(key(x, y, z), r.nextBoolean() ? "minecraft:water_cauldron[level=3]" : "minecraft:cauldron"); return m;
            case "lowcabinet": m.put(key(x, y, z), "minecraft:barrel[facing=up,open=false]"); m.put(key(x, y + 1, z), "minecraft:" + POTS[r.nextInt(POTS.length)]); return m;
            case "bed": {
                String col = COLOURS[r.nextInt(COLOURS.length)];
                m.put(key(x, y, z), "minecraft:" + col + "_bed[facing=" + toWall + ",occupied=false,part=head]");
                m.put(key(x + ox, y, z + oz), "minecraft:" + col + "_bed[facing=" + toWall + ",occupied=false,part=foot]");
                return m;
            }
            case "wardrobe": m.put(key(x, y, z), "minecraft:" + wood + "_planks"); m.put(key(x, y + 1, z), "minecraft:" + wood + "_planks"); return m;
            case "lownight": m.put(key(x, y, z), "minecraft:barrel[facing=up,open=false]"); m.put(key(x, y + 1, z), "minecraft:candle[candles=1,lit=false,waterlogged=false]"); return m;
            case "desk":
                m.put(key(x, y, z), "minecraft:" + wood + "_slab[type=top,waterlogged=false]");
                m.put(key(x, y + 1, z), "minecraft:lantern[hanging=false,waterlogged=false]");
                m.put(key(x + ox, y, z + oz), String.format(st, out));
                return m;
            case "lowchest": m.put(key(x, y, z), "minecraft:chest[facing=" + out + ",type=single,waterlogged=false]"); return m;
            case "lowarmchair": m.put(key(x, y, z), String.format(st, toWall)); return m;
            case "lowlectern": m.put(key(x, y, z), "minecraft:lectern[facing=" + out + ",has_book=false,powered=false]"); return m;
            default: return null;
        }
    }

    /**
     * A landmark's door and the way in behind it: a round plan put the door cell on a grid step just outside its ring (no door was
     * set there, CITY-16 mc-river-hills windmill) or the ring two blocks thick where it crosses a grid diagonal (the door opened onto
     * masonry). The door is set where it is missing, and the cells behind it cleared two high, up to two deep, until the room.
     */
    static void doorway(CityPlan plan, int x, int y, int z, int facing) {
        String d = plan.get(x, y, z);
        int[] in = STEP[(facing + 2) % 4], lat = STEP[(facing + 1) % 4];
        boolean porch = d == null || !d.contains("_door[");
        if (porch) {
            for (int dy = 0; dy <= 1; dy++)
                plan.set(x, y + dy, z, "minecraft:dark_oak_door[facing=" + DIRS[(facing + 2) % 4] + ",half=" + (dy == 0 ? "lower" : "upper") + ",hinge=left,open=false]");
            if (!solid(plan.get(x, y - 1, z))) plan.set(x, y - 1, z, "minecraft:stone_bricks");
        }
        int ix = x, iz = z;
        for (int k = 0; k < 2; k++) {
            if (porch) frame(plan, ix, y, iz, lat);           // a door set out of its ring: walled at its sides, a little porch to the ring
            ix += in[0]; iz += in[1];
            if (!solid(plan.get(ix, y, iz)) && !solid(plan.get(ix, y + 1, iz))) return;   // the room
            if (!solid(plan.get(ix, y - 1, iz))) return;
            plan.set(ix, y, iz, CityPlan.AIR);
            plan.set(ix, y + 1, iz, CityPlan.AIR);
        }
    }

    /** The open cells on both sides of (x, z), two high, walled (with a cap over the porch). */
    static void frame(CityPlan plan, int x, int y, int z, int[] lat) {
        for (int sgn = -1; sgn <= 1; sgn += 2)
            for (int dy = 0; dy <= 2; dy++)
                if (!solid(plan.get(x + lat[0] * sgn, y + dy, z + lat[1] * sgn))) plan.set(x + lat[0] * sgn, y + dy, z + lat[1] * sgn, "minecraft:stone_bricks");
        if (!solid(plan.get(x, y + 2, z))) plan.set(x, y + 2, z, "minecraft:stone_brick_slab[type=bottom]");
    }

    /**
     * A door with something solid right before or behind it (feet or head): walled up with the wall beside it, but a house's street
     * door. Returns the doors walled up.
     */
    static int backDoors(CityPlan plan, java.util.function.IntBinaryOperator ground) {
        return backDoors(plan, ground, false);
    }

    /**
     * As {@link #backDoors(CityPlan, java.util.function.IntBinaryOperator)}; {@code high} (CITY-40, v46): a back door whose outside
     * ground (graded: the grade's turf is written after the plan, where it writes nothing) stands at its threshold or above is walled
     * up too - the checks' capital: a garden door one block under a graded bank, no way out through it.
     */
    static int backDoors(CityPlan plan, java.util.function.IntBinaryOperator ground, boolean high) {
        Set<Long> street = new HashSet<>();
        for (CityPlan.House h : plan.houses) street.add(key(h.doorX, h.doorY, h.doorZ));
        List<int[]> doors = new ArrayList<>();
        plan.forEach((x, y, z, id) -> { if (id.contains("_door[") && id.contains("half=lower") && !id.contains("trapdoor")) doors.add(new int[]{x, y, z}); });
        int n = 0;
        for (int[] p : doors) {
            if (street.contains(key(p[0], p[1], p[2]))) continue;
            String s = plan.get(p[0], p[1], p[2]);
            int f = -1;
            for (int k = 0; k < 4; k++) if (s.contains("facing=" + DIRS[k])) f = k;
            if (f < 0) continue;
            boolean blocked = false;
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                int ax = p[0] + STEP[f][0] * sgn, az = p[2] + STEP[f][1] * sgn;
                for (int dy = 0; dy <= 1; dy++) {
                    String b = plan.get(ax, p[1] + dy, az);
                    if (solid(b) && !b.contains("_slab[") && !b.contains("_stairs[") && !(b.contains("_carpet"))) blocked = true;
                }
                // CITY-16 (user 11-03 screenshot: a back door on a hill high over the street below): nothing to step out onto, the
                // ground two or more below the threshold
                if (ground != null && !under(plan, ground, ax, p[1] - 1, az) && !under(plan, ground, ax, p[1] - 2, az)) blocked = true;
                if (high && ground != null && plan.get(ax, p[1], az) == null && ground.applyAsInt(ax, az) >= p[1]) blocked = true;
            }
            if (!blocked) continue;
            int[] lat = STEP[(f + 1) % 4];
            for (int dy = 0; dy <= 1; dy++) {
                String w = plan.get(p[0] + lat[0], p[1] + dy, p[2] + lat[1]);
                if (!solid(w) || w.contains("glass") || w.contains("_door")) w = plan.get(p[0] - lat[0], p[1] + dy, p[2] - lat[1]);
                if (!solid(w) || w.contains("glass") || w.contains("_door")) w = "minecraft:bricks";
                plan.set(p[0], p[1] + dy, p[2], w);
            }
            n++;
        }
        return n;
    }
}
