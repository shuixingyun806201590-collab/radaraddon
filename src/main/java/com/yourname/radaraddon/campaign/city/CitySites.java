package com.yourname.radaraddon.campaign.city;

import java.util.function.UnaryOperator;

/**
 * CITY-37 (user 11-13 "研究一下怎么做 ... 工地建筑 ... 学习一定要全面"; docs/ai/research/2026-11-13-city-highrise-construction.md,
 * part B): a lot of the town where a house is going up instead of standing, at one of four stages of a Dutch site of 1900-1950 -
 * <ol>
 * <li>{@link #PIT}: the pit dug, its sides shored with planks and strutted across, ground water standing in it (B2 32);</li>
 * <li>{@link #PILES}: the pit dry, rows of pile heads in it, a pile driver over it (B4 42);</li>
 * <li>{@link #WALLS}: the walls up one or more storeys and a few courses more, racked back from the corners (B5 S4/S5), the window
 * openings with their lintels, the floors laid, a ladder up, a timber scaffold along the front (B3 33);</li>
 * <li>{@link #TOPPED}: the walls at their full height, the roof's rafters on them and the flag on the ridge ("vlag in top", B5 S6).</li>
 * </ol>
 * Every site is hoarded round on its lot (a gate onto the street, a bill or two on it), and where its back yard has room a site hut
 * and the stacks of bricks and timber. All of it within the lot ({@code rect}), from its surface ({@code floor - 1}) down to the pit.
 * Pure: the lot's own frame (CityHouses.Local: u across its front, v from the street back, y over the floor).
 */
public final class CitySites {
    private CitySites() {}

    public static final int PIT = 0, PILES = 1, WALLS = 2, TOPPED = 3;
    public static final String[] STAGES = {"pit", "piles", "walls", "topped"};

    /** Smallest lot a site takes: a shell 3 wide (a canal house's gap) and the scaffold, hoarding and shell 3 + 5 deep. */
    public static final int MIN_W = 5, MIN_D = 10;

    static final String PLANKS = "minecraft:spruce_planks", POST = "minecraft:spruce_fence", BOARD = "minecraft:spruce_slab[type=bottom,waterlogged=false]",
            CAP = "minecraft:spruce_slab[type=bottom,waterlogged=false]", LOG = "minecraft:stripped_spruce_log", MUD = "minecraft:mud", WATER = "minecraft:water[level=0]";

    /** The site's geometry, for the checks: the lot, its floor and front, the stage; the shell's u0, u1, v0, v1; its gate's u. */
    public static final class Site {
        public final int[] rect;
        public final int floor, facing, stage, u0, u1, v0, v1, gate, top;
        /** The positions the site wrote (CityPlan.pack), for the checks: what stands on it is its own. */
        public final java.util.Set<Long> blocks;

        Site(int[] rect, int floor, int facing, int stage, int u0, int u1, int v0, int v1, int gate, int top, java.util.Set<Long> blocks) {
            this.rect = rect; this.floor = floor; this.facing = facing; this.stage = stage;
            this.u0 = u0; this.u1 = u1; this.v0 = v0; this.v1 = v1; this.gate = gate; this.top = top; this.blocks = blocks;
        }

        /** World x, z of a lot cell (u, v). */
        public int x(int u, int v) { return new CityHouses.Local(rect, facing, floor).x(u, v); }
        public int z(int u, int v) { return new CityHouses.Local(rect, facing, floor).z(u, v); }
        public int w() { return new CityHouses.Local(rect, facing, floor).w; }
        public int d() { return new CityHouses.Local(rect, facing, floor).d; }
    }

    /** Fits a site: the lot wide and deep enough. */
    static boolean fits(int[] rect, int facing) {
        CityHouses.Local l = new CityHouses.Local(rect, facing, 0);
        return l.w >= MIN_W && l.d >= MIN_D;
    }

    /**
     * Lays the site on the lot (its surface at floor - 1, as CityPlanner.foundation leaves it), its shell {@code floors} storeys of 4
     * in the town's wall ({@code colour} of bricks), from {@code hash} its details. MUT_LOOSE_SCAFFOLD: the scaffold's posts left
     * out; MUT_UNSHORED_PIT: the pit's sides not planked.
     */
    static Site build(CityPlan plan, int[] rect, int floor, int facing, int stage, int floors, long hash, UnaryOperator<String> colour, CityParams p) {
        CityHouses.Local l = new CityHouses.Local(rect, facing, floor);
        java.util.Set<Long> wrote = new java.util.HashSet<>();
        Put put = (u, y, v, id) -> { plan.set(l.x(u, v), floor + y, l.z(u, v), id); wrote.add(CityPlan.pack(l.x(u, v), floor + y, l.z(u, v))); };
        int w = l.w, d = l.d;
        int u0 = 1, u1 = w - 2, v0 = 3, v1 = Math.min(d - 2, v0 + 9);
        String wall = colour == null ? "minecraft:bricks" : colour.apply("minecraft:bricks");
        String front = l.name(0), back = l.name(2), right = l.name(1), left = l.name(3);
        String axisU = (facing == 0 || facing == 2) ? "x" : "z", axisV = axisU.equals("x") ? "z" : "x";
        // the yard: trodden earth and gravel over the lot, the air over it clear
        for (int u = 0; u < w; u++)
            for (int v = 0; v < d; v++) {
                long hh = mix(hash, u, v);
                put.set(u, -1, v, (hh & 7) < 3 ? "minecraft:coarse_dirt" : (hh & 7) < 5 ? "minecraft:gravel" : (hh & 7) < 6 ? "minecraft:dirt" : "minecraft:packed_mud");
                for (int y = 0; y <= 4; y++) put.set(u, y, v, CityPlan.AIR);
            }
        // the hoarding: planks 2 high and capped round the lot, a gate 2 wide onto the street, a bill or two on its front
        int gate = Math.max(1, w / 2 - 1);
        String[] bills = {"minecraft:red_terracotta", "minecraft:yellow_terracotta", "minecraft:blue_terracotta", "minecraft:white_terracotta"};
        for (int u = 0; u < w; u++)
            for (int v = 0; v < d; v++) {
                boolean rim = u == 0 || v == 0 || u == w - 1 || v == d - 1;
                if (!rim) continue;
                boolean inGate = v == 0 && (u == gate || u == gate + 1);
                if (inGate) {
                    put.set(u, 0, v, "minecraft:spruce_fence_gate[facing=" + front + ",in_wall=false,open=false,powered=false]");
                    put.set(u, 1, v, CityPlan.AIR);
                } else {
                    boolean bill = v == 0 && u != 0 && u != w - 1 && Math.floorMod(mix(hash, u, 77), 5) == 0;
                    put.set(u, 0, v, PLANKS);
                    put.set(u, 1, v, bill ? bills[(int) Math.floorMod(mix(hash, u, 78), bills.length)] : PLANKS);
                }
                put.set(u, 2, v, CAP);
            }
        if (stage == PILES && u1 - u0 < 4) stage = PIT;                 // a pile driver needs the room between its posts
        int top;
        boolean shore = !p.mut(CityParams.MUT_UNSHORED_PIT);
        if (stage == PIT || stage == PILES) {
            // the pit 3 deep under the yard, a floor of mud under it; its sides planked (sheet piling) and strutted across
            for (int u = u0; u <= u1; u++)
                for (int v = v0; v <= v1; v++) {
                    boolean side = u == u0 || u == u1 || v == v0 || v == v1;
                    put.set(u, -5, v, MUD);
                    for (int y = -4; y <= -1; y++) put.set(u, y, v, side ? (shore ? PLANKS : "minecraft:dirt") : y == -4 ? (stage == PIT ? WATER : MUD) : CityPlan.AIR);
                }
            for (int u = u0 + 2; u < u1; u += 3)                          // struts across, from shoring to shoring
                for (int v = v0 + 1; v < v1; v++) put.set(u, -2, v, LOG + "[axis=" + axisV + "]");
            for (int y = -3; y <= -1; y++) put.set(u0 + 1, y, v1 - 1, "minecraft:ladder[facing=" + right + ",waterlogged=" + (y == -4) + "]");
            if (stage == PILES) {
                // pile heads in two rows along the walls to come, every 2; the pile driver over the middle one, its hammer up
                for (int v = v0 + 1; v < v1; v += 2) for (int u : new int[]{u0 + 1, u1 - 1}) put.set(u, -4, v, LOG + "[axis=y]");
                int uc = (u0 + u1) / 2, vc = (v0 + v1) / 2;
                int hgt = 12;
                for (int y = -4; y <= hgt; y++) { put.set(uc - 1, y, vc, LOG + "[axis=y]"); put.set(uc + 1, y, vc, LOG + "[axis=y]"); }
                for (int u = uc - 1; u <= uc + 1; u++) put.set(u, hgt + 1, vc, LOG + "[axis=" + axisU + "]");
                for (int y = 6; y <= hgt; y++) put.set(uc, y, vc, "minecraft:chain[axis=y,waterlogged=false]");
                put.set(uc, 5, vc, "minecraft:iron_block");
                for (int y = -4; y <= 1; y++) put.set(uc, y, vc, LOG + "[axis=y]");   // the pile going in under it
                for (int u = uc - 1; u <= uc + 1; u++) put.set(u, -4, vc + 1, PLANKS);   // its sole on the pit's floor
            }
            top = 2;
        } else {
            int full = floors * 4;
            int built = stage == TOPPED ? floors : 1 + (int) Math.floorMod(hash >>> 8, Math.max(1, floors - 1));
            int courses = stage == TOPPED ? 0 : 1 + (int) Math.floorMod(hash >>> 12, 3);
            int base = Math.min(full, built * 4 + courses);              // the wall's top course in the middle, racked up to the corners
            int highest = 0;
            for (int u = u0; u <= u1; u++)
                for (int v = v0; v <= v1; v++) {
                    boolean side = u == u0 || u == u1 || v == v0 || v == v1;
                    if (!side) continue;
                    int along = (u == u0 || u == u1) ? Math.min(v - v0, v1 - v) : Math.min(u - u0, u1 - u);
                    int h = stage == TOPPED ? full : Math.min(full, base + Math.max(0, 2 - along));
                    highest = Math.max(highest, h);
                    for (int y = 0; y < h; y++) {
                        boolean frontBack = v == v0 || v == v1;
                        int f = y / 4, k = y % 4, m = Math.floorMod(u - u0, 3);
                        boolean opening = frontBack && along > 0 && u > u0 && u < u1 && m != 0 && (k == 1 || k == 2) && y + 1 < h;
                        boolean door = v == v0 && f == 0 && (k == 0 || k == 1) && (u == gate || u == gate + 1) && u > u0 && u < u1;
                        boolean lintel = frontBack && along > 0 && k == 3 && m != 0 && u > u0 && u < u1;
                        if (opening || door) put.set(u, y, v, CityPlan.AIR);
                        else put.set(u, y, v, lintel ? LOG + "[axis=" + axisU + "]" : wall);
                    }
                }
            // the floors laid on every storey done (a hole at the back left for the ladder), the ground floor's earth
            for (int f = 1; f <= built && f * 4 - 1 < full; f++)
                for (int u = u0 + 1; u < u1; u++)
                    for (int v = v0 + 1; v < v1; v++) {
                        boolean hole = u == u0 + 1 && (v == v1 - 1 || v == v1 - 2);
                        put.set(u, f * 4 - 1, v, hole ? CityPlan.AIR : PLANKS);
                    }
            int ladderTop = Math.min(built * 4 - 1, full - 1);
            for (int y = 0; y <= ladderTop; y++) put.set(u0 + 1, y, v1 - 1, "minecraft:ladder[facing=" + right + ",waterlogged=false]");
            // the scaffold along the front: posts every 2 in the second row, a board walk on every lift against the wall, the rail
            int liftTop = stage == TOPPED ? full : highest;
            boolean posts = !p.mut(CityParams.MUT_LOOSE_SCAFFOLD);
            for (int u = u0; u <= u1; u += 2)
                if (posts) for (int y = 0; y <= liftTop + 1; y++) put.set(u, y, 1, POST);
            for (int y = 3; y <= liftTop - 1; y += 4)
                for (int u = u0; u <= u1; u++) {
                    put.set(u, y, 2, BOARD);
                    if (Math.floorMod(u - u0, 2) == 1) put.set(u, y + 1, 1, POST);   // the rail between the posts
                }
            top = liftTop + 1;
            if (stage == TOPPED) {
                // the rafters every 3 from the end walls in, up from the front and back walls to the ridge beam; the flag on its end
                int span = v1 - v0, rise = span / 2, ridge = full + rise;
                for (int u = u0 + 1; u <= u1 - 1; u += 3) {
                    for (int k = 0; k < rise; k++) {
                        put.set(u, full + k, v0 + k, "minecraft:spruce_stairs[facing=" + back + ",half=bottom,shape=straight,waterlogged=false]");
                        put.set(u, full + k, v1 - k, "minecraft:spruce_stairs[facing=" + front + ",half=bottom,shape=straight,waterlogged=false]");
                    }
                }
                int vm = v0 + rise;
                for (int u = u0 + 1; u <= u1 - 1; u++) put.set(u, ridge, vm, LOG + "[axis=" + axisU + "]");
                if (span % 2 == 1) for (int u = u0 + 1; u <= u1 - 1; u += 3) put.set(u, ridge, vm + 1, LOG + "[axis=" + axisU + "]");
                for (int y = full; y <= ridge + 5; y++) put.set(u1, y, vm, POST);
                String[] flag = {"minecraft:red_wool", "minecraft:white_wool", "minecraft:blue_wool"};
                for (int k = 0; k < 3; k++) for (int s = 1; s <= 2; s++) put.set(u1, ridge + 5 - k, vm + s, flag[k]);
                top = ridge + 6;
            }
        }
        // the back yard: the site hut and the stacks, where there is room
        int yard = d - 2 - v1;
        if (yard >= 5 && w >= 7) {
            int hu0 = w - 4, hv0 = d - 5;                                 // a hut 3 x 4: planks, a felt roof, a door to the front
            for (int u = hu0; u <= hu0 + 2; u++)
                for (int v = hv0; v <= hv0 + 3; v++) {
                    boolean edge = u == hu0 || u == hu0 + 2 || v == hv0 || v == hv0 + 3;
                    for (int y = 0; y <= 1; y++) put.set(u, y, v, edge ? PLANKS : CityPlan.AIR);
                    put.set(u, 2, v, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]");
                }
            put.set(hu0 + 1, 0, hv0, "minecraft:spruce_door[facing=" + back + ",half=lower,hinge=left,open=false,powered=false]");
            put.set(hu0 + 1, 1, hv0, "minecraft:spruce_door[facing=" + back + ",half=upper,hinge=left,open=false,powered=false]");
            put.set(hu0, 1, hv0 + 2, "minecraft:glass_pane");
            put.set(hu0 + 1, 0, hv0 + 2, "minecraft:crafting_table");
            put.set(hu0 + 1, 0, hv0 + 1, CityPlan.AIR);
            put.set(hu0 + 1, 1, hv0 + 1, CityPlan.AIR);
            // bricks on a pallet, timber in a stack
            for (int u = 1; u <= 2; u++) for (int v = d - 4; v <= d - 3; v++) { put.set(u, 0, v, BOARD); put.set(u, 1, v, wall); }
            if (w - 4 > 4) for (int u = 3; u <= Math.min(5, hu0 - 2); u++) { put.set(u, 0, d - 3, LOG + "[axis=" + axisU + "]"); if (u < 5) put.set(u, 1, d - 3, LOG + "[axis=" + axisU + "]"); }
        } else if (stage == PIT || stage == PILES) {
            // the spoil: earth heaped in the front strip by the hoarding
            for (int u = 1; u <= Math.min(3, w - 2); u++) for (int v = 1; v <= 2; v++) { if (u == gate || u == gate + 1) continue; put.set(u, 0, v, "minecraft:dirt"); }
        }
        Site s = new Site(rect, floor, facing, stage, u0, u1, v0, v1, gate, top, wrote);
        plan.sites.add(s);
        return s;
    }

    interface Put { void set(int u, int y, int v, String id); }

    static long mix(long h, int a, int b) {
        long x = h ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        x ^= x >>> 31; x *= 0xBF58476D1CE4E5B9L; x ^= x >>> 29;
        return x;
    }
}
