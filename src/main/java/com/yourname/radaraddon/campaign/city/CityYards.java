package com.yourname.radaraddon.campaign.city;

import java.util.function.UnaryOperator;

/**
 * CITY-41 (v47; user 11-16 "可以 那就照你的来" to CITY-40's "街区更深以后，背后的花园变大了 ... 可以在大院子里放后屋或作坊"): the
 * buildings in a block's yard, as the back yards of a Dutch or German town block of 1900 had them behind the street houses
 * (Hinterhof: the joiner's or the smith's workshop, a row of stables or coach houses, the merchant's storehouse with its hoist), each
 * reached from the street by a yard path between the houses (CityPlanner.yards).
 * <ul>
 * <li>{@link #WORKSHOP}: one storey of the town's brick under a gable roof of its tiles (the ridge along the front), windows round,
 * the bench, the anvil, the grindstone, the smithing table, the furnace, barrels and lamps;</li>
 * <li>{@link #SHEDS}: a row of two or three stables or coach houses, a door each, a lean roof of the town's tile slabs over them;
 * hay, a trough and a lamp in each;</li>
 * <li>{@link #STORE}: a storehouse of two floors (a ladder up through a hatch), its gable to the yard with the loading door under
 * the hoist beam and its chain; barrels, crates, hay and a lamp on each floor.</li>
 * </ul>
 * Every one: its door in the middle of its front (the yard path's end before it), the cells inside the door and outside it clear
 * two high, the walls closed round it, a lamp on every floor (no mob spawns inside), its roof stairs of the town's tiles (no wooden
 * stair: the checks take a wooden one for a staircase), every one facing up its slope. Pure: the lot's own frame (CityHouses.Local:
 * u across its front, v from the front back, y over the floor; the floor block at y = -1).
 */
public final class CityYards {
    private CityYards() {}

    public static final int WORKSHOP = 0, SHEDS = 1, STORE = 2;
    public static final String[] KINDS = {"workshop", "sheds", "store"};
    /** The sizes {w across the front, d back} each kind is built in, the first that fits taken. */
    static final int[][][] SIZES = {{{9, 7}, {7, 7}, {7, 9}}, {{13, 5}, {9, 5}}, {{7, 9}}};
    /** The storeys of each kind (a lamp on each). */
    public static final int[] STOREYS = {1, 1, 2};

    /** A yard building: its kind, rect {x0, z0, x1, z1}, floor, front's facing, its door (x, y, z), its height over the floor. */
    public static final class Yard {
        public final int kind, floor, facing, doorX, doorY, doorZ, height;
        public final int[] rect;
        /** The positions it wrote (CityPlan.pack). */
        public final java.util.Set<Long> blocks;

        Yard(int kind, int[] rect, int floor, int facing, int doorX, int doorY, int doorZ, int height, java.util.Set<Long> blocks) {
            this.kind = kind; this.rect = rect; this.floor = floor; this.facing = facing;
            this.doorX = doorX; this.doorY = doorY; this.doorZ = doorZ; this.height = height; this.blocks = blocks;
        }
    }

    interface Put { void set(int u, int y, int v, String id); }

    static long mix(long h, int a, int b) {
        long x = h ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        x ^= x >>> 31; x *= 0xBF58476D1CE4E5B9L; x ^= x >>> 29; x *= 0x94D049BB133111EBL; x ^= x >>> 32;
        return x;
    }

    /**
     * Lays a yard building of {@code kind} on {@code rect} facing {@code facing} (its front, the door in its middle, toward the yard
     * path), its floor at {@code floor} (the ground made at floor - 1 by the planner's foundation), the town's brick and tiles by
     * {@code colour} (null: as written), its details from {@code hash}.
     */
    static Yard build(CityPlan plan, int kind, int[] rect, int floor, int facing, long hash, UnaryOperator<String> colour) {
        CityHouses.Local l = new CityHouses.Local(rect, facing, floor);
        java.util.Set<Long> wrote = new java.util.HashSet<>();
        UnaryOperator<String> c = colour == null ? s -> s : colour;
        Put put = (u, y, v, id) -> { plan.set(l.x(u, v), floor + y, l.z(u, v), c.apply(id)); wrote.add(CityPlan.pack(l.x(u, v), floor + y, l.z(u, v))); };
        int w = l.w, d = l.d, du = w / 2;
        String front = l.name(0), back = l.name(2), right = l.name(1), left = l.name(3);
        String axisU = (facing == 0 || facing == 2) ? "x" : "z", axisV = axisU.equals("x") ? "z" : "x";
        int height;
        switch (kind) {
            case SHEDS: height = sheds(put, w, d, hash, front, back, right, left); break;
            case STORE: height = store(put, w, d, du, hash, front, back, right, left, axisV); break;
            default: height = workshop(put, w, d, du, hash, front, back, right, left);
        }
        return new Yard(kind, rect, floor, facing, l.x(du, 0), floor, l.z(du, 0), height, wrote);
    }

    static String door(String facing, boolean upper) {
        return "minecraft:spruce_door[facing=" + facing + ",half=" + (upper ? "upper" : "lower") + ",hinge=left,open=false,powered=false]";
    }

    static final String WALL = "minecraft:bricks", CORNER = "minecraft:stone_bricks", PANE = "minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]",
            LAMP = "minecraft:lantern[hanging=false,waterlogged=false]", HANG = "minecraft:lantern[hanging=true,waterlogged=false]";

    static String stair(String facing) {
        return "minecraft:deepslate_tile_stairs[facing=" + facing + ",half=bottom,shape=straight,waterlogged=false]";
    }

    /** Walls round the lot from y0 to y1 (corners of stone), the cells inside cleared from 0 to {@code clear}. */
    static void shell(Put put, int w, int d, int y1, int clear) {
        for (int u = 0; u < w; u++)
            for (int v = 0; v < d; v++) {
                boolean edge = u == 0 || v == 0 || u == w - 1 || v == d - 1, corner = (u == 0 || u == w - 1) && (v == 0 || v == d - 1);
                for (int y = 0; y <= (edge ? y1 : clear); y++) put.set(u, y, v, edge ? (corner ? CORNER : WALL) : CityPlan.AIR);
            }
    }

    /** The door in the front's middle, two high, the cell inside it and the one over the threshold outside clear. */
    static void doorAt(Put put, int du, String back) {
        put.set(du, 0, 0, door(back, false));
        put.set(du, 1, 0, door(back, true));
        put.set(du, 0, 1, CityPlan.AIR);
        put.set(du, 1, 1, CityPlan.AIR);
    }

    /**
     * A gable roof from y0 with its ridge along u (slopes to the front and the back; eaves one over the walls), the gable ends at
     * u = 0 and w - 1 walled up under it. Returns the ridge's height.
     */
    static int roofAlongU(Put put, int w, int d, int y0, String front, String back) {
        int k = 0;
        for (; ; k++) {
            int vf = k - 1, vb = d - k, y = y0 + k;
            if (vf > vb) break;
            for (int u = 0; u < w; u++) {
                if (vf == vb) { put.set(u, y, vf, "minecraft:deepslate_tiles"); continue; }
                put.set(u, y, vf, stair(back));                // the front slope climbs back to the ridge
                put.set(u, y, vb, stair(front));
                if (vf + 1 == vb) put.set(u, y + 1, vf, "minecraft:deepslate_tile_slab[type=bottom,waterlogged=false]");
            }
            for (int v = Math.max(0, vf + 1); v <= Math.min(d - 1, vb - 1); v++) { put.set(0, y, v, WALL); put.set(w - 1, y, v, WALL); }
            if (vf + 1 >= vb) { k++; break; }
        }
        return y0 + k;
    }

    static int workshop(Put put, int w, int d, int du, long hash, String front, String back, String right, String left) {
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) put.set(u, -1, v, (mix(hash, u, v) & 3) == 0 ? "minecraft:cobblestone" : "minecraft:polished_andesite");
        shell(put, w, d, 4, 4);                                  // the walls up to the eaves' course (no slot under the roof)
        doorAt(put, du, back);
        // windows: two each side, the back's, one either side of the door
        for (int v = 2; v <= d - 3; v += 2) for (int y = 1; y <= 2; y++) { put.set(0, y, v, PANE); put.set(w - 1, y, v, PANE); }
        for (int u = 2; u <= w - 3; u += 2) for (int y = 1; y <= 2; y++) put.set(u, y, d - 1, PANE);
        for (int u : new int[]{du - 2, du + 2}) if (u >= 1 && u <= w - 2) for (int y = 1; y <= 2; y++) put.set(u, y, 0, PANE);
        int top = roofAlongU(put, w, d, 4, front, back);
        // the trade along the back wall and the sides (the door's way in kept clear)
        String[] bench = {"minecraft:crafting_table", "minecraft:anvil[facing=" + right + "]", "minecraft:smithing_table", "minecraft:grindstone[face=floor,facing=" + front + "]",
                "minecraft:fletching_table", "minecraft:stonecutter[facing=" + front + "]", "minecraft:cartography_table"};
        int b0 = (int) Math.floorMod(hash >>> 7, bench.length);
        for (int u = 1, k = 0; u <= w - 2; u++, k++) put.set(u, 0, d - 2, bench[(b0 + k) % bench.length]);
        put.set(1, 0, 2, "minecraft:blast_furnace[facing=" + right + ",lit=false]");
        put.set(1, 0, 1, "minecraft:barrel[facing=up,open=false]");
        put.set(1, 1, 1, LAMP);
        put.set(w - 2, 0, 1, "minecraft:barrel[facing=up,open=false]");
        put.set(w - 2, 1, 1, LAMP);
        put.set(w - 2, 0, 2, "minecraft:chest[facing=" + left + ",type=single,waterlogged=false]");
        if (d >= 9) put.set(1, 0, 4, "minecraft:furnace[facing=" + right + ",lit=false]");
        return top;
    }

    static int sheds(Put put, int w, int d, long hash, String front, String back, String right, String left) {
        boolean stable = (hash & 1) == 0;
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) put.set(u, -1, v, stable ? ((mix(hash, u, v) & 1) == 0 ? "minecraft:coarse_dirt" : "minecraft:packed_mud") : "minecraft:stone");
        shell(put, w, d, 2, 2);
        int bays = (w - 1) / 4;
        for (int b = 0; b < bays; b++) {
            int u0 = 4 * b, mid = u0 + 2;
            if (b > 0) for (int v = 1; v <= d - 2; v++) for (int y = 0; y <= 2; y++) put.set(u0, y, v, WALL);   // the walls between the bays
            doorAt(put, mid, back);
            put.set(mid, 1, d - 1, PANE);
            put.set(mid, 2, 2, HANG);                            // under the roof slabs: a lamp each
            if (stable) {
                put.set(u0 + 1, 0, d - 2, "minecraft:hay_block[axis=y]");
                put.set(u0 + 3, 0, d - 2, "minecraft:cauldron");
            } else {
                put.set(u0 + 1, 0, d - 2, "minecraft:barrel[facing=up,open=false]");
                put.set(u0 + 3, 0, d - 2, "minecraft:chest[facing=" + front + ",type=single,waterlogged=false]");
            }
        }
        // the lean roof: the town's tile slabs over it and a block beyond its front
        for (int u = 0; u < w; u++) for (int v = -1; v < d; v++) put.set(u, 3, v, "minecraft:deepslate_tile_slab[type=bottom,waterlogged=false]");
        return 3;
    }

    static int store(Put put, int w, int d, int du, long hash, String front, String back, String right, String left, String axisV) {
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) put.set(u, -1, v, "minecraft:spruce_planks");
        shell(put, w, d, 8, 8);                                  // the walls up to the eaves' course
        doorAt(put, du, back);
        // the upper floor, a hatch by the side wall with the ladder up through it
        for (int u = 1; u <= w - 2; u++) for (int v = 1; v <= d - 2; v++) put.set(u, 4, v, "minecraft:spruce_planks");
        for (int y = 0; y <= 4; y++) put.set(1, y, d - 2, "minecraft:ladder[facing=" + right + ",waterlogged=false]");
        // windows on both floors along the sides
        for (int v = 2; v <= d - 3; v += 2) for (int y : new int[]{1, 2, 6}) { put.set(0, y, v, PANE); put.set(w - 1, y, v, PANE); }
        // the loading door over the front door, railed, the hoist beam and its chain over it
        put.set(du, 5, 0, CityPlan.AIR);
        put.set(du, 6, 0, CityPlan.AIR);
        put.set(du, 5, 1, "minecraft:spruce_fence[east=false,north=false,south=false,waterlogged=false,west=false]");
        // the gable to the front: courses along v (the ridge back from the front), the gable ends walled up under it
        int k = 0, y0 = 8;
        for (; ; k++) {
            int ul = k - 1, ur = w - k, y = y0 + k;
            if (ul > ur) break;
            for (int v = -1; v <= d; v++) {
                if (ul == ur) { put.set(ul, y, v, "minecraft:deepslate_tiles"); continue; }
                put.set(ul, y, v, stair(right));
                put.set(ur, y, v, stair(left));
                if (ul + 1 == ur) put.set(ul, y + 1, v, "minecraft:deepslate_tile_slab[type=bottom,waterlogged=false]");
            }
            for (int u = Math.max(0, ul + 1); u <= Math.min(w - 1, ur - 1); u++) { put.set(u, y, 0, WALL); put.set(u, y, d - 1, WALL); }
            if (ul + 1 >= ur) { k++; break; }
        }
        put.set(du, y0 + 1, 0, "minecraft:stripped_spruce_log[axis=" + axisV + "]");
        put.set(du, y0 + 1, -1, "minecraft:stripped_spruce_log[axis=" + axisV + "]");
        put.set(du, y0, -1, "minecraft:chain[axis=y,waterlogged=false]");
        put.set(du, y0 - 1, -1, "minecraft:chain[axis=y,waterlogged=false]");
        // the goods: barrels and crates below, hay and sacks above; a lamp on each floor
        for (int v = 2; v <= d - 3; v++) { put.set(w - 2, 0, v, (v & 1) == 0 ? "minecraft:barrel[facing=up,open=false]" : "minecraft:chest[facing=" + left + ",type=single,waterlogged=false]"); }
        put.set(w - 2, 1, 2, LAMP);
        for (int v = 2; v <= d - 3; v++) put.set(w - 2, 5, v, (v & 1) == 0 ? "minecraft:hay_block[axis=y]" : "minecraft:barrel[facing=up,open=false]");
        put.set(w - 2, 6, 2, LAMP);
        put.set(1, 5, 2, "minecraft:barrel[facing=up,open=false]");
        return y0 + k;
    }
}
