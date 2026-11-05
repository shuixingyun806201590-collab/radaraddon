package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.Set;

/**
 * CITY-27 (user 11-05 "识别这个海湾或者说入海口水体来建造大型港口"): the great port's works as blocks - a portal crane of Create
 * girders, a moored freighter, a harbour light, a stack of containers. Each is laid out in a frame of two compass units: u along
 * (the quay, the pier, the hull) and v across (toward the water, the beam).
 */
final class CityPortWorks {
    private CityPortWorks() {
    }

    static final int CRANE_LEGS = 4, CRANE_SPAN = 3, CRANE_HIGH = 9, CRANE_REACH = 8, CRANE_BACK = 7;

    /**
     * The cells a portal crane stands on (its four legs): at (x, z) on the quay's edge, the next 3 along u, and 4 back from the
     * water (v points out over the water).
     */
    static long[] craneLegs(int x, int z, int ux, int uz, int vx, int vz) {
        return new long[]{CityPlan.cell(x, z), CityPlan.cell(x + ux * CRANE_SPAN, z + uz * CRANE_SPAN), CityPlan.cell(x - vx * CRANE_LEGS, z - vz * CRANE_LEGS),
                CityPlan.cell(x + ux * CRANE_SPAN - vx * CRANE_LEGS, z + uz * CRANE_SPAN - vz * CRANE_LEGS)};
    }

    /** The boom's end over the water (where its hook hangs). */
    static long craneHook(int x, int z, int ux, int uz, int vx, int vz) {
        return CityPlan.cell(x + ux + vx * CRANE_REACH, z + uz + vz * CRANE_REACH);
    }

    /**
     * A portal crane (a harbour's level-luffing crane, plainly): four girder legs 9 high, a frame of girders over them, a boom
     * along v from 7 back (a counterweight) to 8 out over the water, a yellow cab, a rope pulley at the boom's end with its rope
     * and magnet.
     */
    static void crane(CityPlan plan, int x, int z, int ux, int uz, int vx, int vz, int lev) {
        int top = lev + CRANE_HIGH;
        for (long c : craneLegs(x, z, ux, uz, vx, vz))
            for (int y = lev + 1; y <= top; y++) plan.set(CityPlan.cellX(c), y, CityPlan.cellZ(c), CityBlocks.GIRDER);
        for (int u = 0; u <= CRANE_SPAN; u++)
            for (int v : new int[]{0, -CRANE_LEGS}) plan.set(x + ux * u + vx * v, top, z + uz * u + vz * v, CityBlocks.GIRDER);
        for (int v = -CRANE_LEGS; v <= 0; v++)
            for (int u : new int[]{0, CRANE_SPAN}) plan.set(x + ux * u + vx * v, top, z + uz * u + vz * v, CityBlocks.GIRDER);
        for (int v = -CRANE_BACK + 1; v <= CRANE_REACH; v++) plan.set(x + ux + vx * v, top + 1, z + uz + vz * v, CityBlocks.GIRDER);   // the boom
        for (int y = top + 1; y <= top + 2; y++) plan.set(x + ux - vx * CRANE_BACK, y, z + uz - vz * CRANE_BACK, "minecraft:iron_block");   // its counterweight
        for (int v = 0; v <= 1; v++) {                                                                                              // the cab
            plan.set(x + ux * 2 + vx * v, top + 1, z + uz * 2 + vz * v, v == 1 ? "minecraft:glass" : "minecraft:yellow_concrete");
            plan.set(x + ux * 2 + vx * v, top + 2, z + uz * 2 + vz * v, "minecraft:yellow_concrete");
        }
        int hx = x + ux + vx * CRANE_REACH, hz = z + uz + vz * CRANE_REACH;
        plan.set(hx, top, hz, CityBlocks.PULLEY);
        for (int y = top - 3; y <= top - 1; y++) plan.set(hx, y, hz, CityBlocks.ROPE);
        plan.set(hx, top - 4, hz, CityBlocks.MAGNET);
    }

    /** A freighter 30 long and 9 across; where it does not fit, a coaster 22 by 7. */
    static final int[][] SHIPS = {{30, 9}, {22, 7}};

    /** A ship's hull columns: len along u from (x, z) (its stern at u 0), beam across v; its bow tapers. */
    static Set<Long> hull(int x, int z, int ux, int uz, int vx, int vz, int len, int beam) {
        Set<Long> out = new HashSet<>();
        for (int k = 0; k < len; k++) {
            int in = taper(k, len, beam);
            for (int b = in; b < beam - in; b++) out.add(CityPlan.cell(x + ux * k + vx * b, z + uz * k + vz * b));
        }
        return out;
    }

    private static int taper(int k, int len, int beam) {
        return k >= len - 5 ? Math.min(beam / 3, k - (len - 6)) : 0;
    }

    /**
     * A moored freighter on water whose surface is {@code ws}: solid under the waterline (no air to flood), a red boot-top at it, a
     * black hull to the main deck at ws + 2 with a railing over it, two tiers of containers on its hatches, a white superstructure
     * aft with its bridge windows, a red funnel with a black top, a mast with a light at the bow.
     */
    static void freighter(CityPlan plan, int x, int z, int ux, int uz, int vx, int vz, int ws, long seed, int len, int beam) {
        int deck = ws + 2;
        for (int k = 0; k < len; k++) {
            int in = taper(k, len, beam);
            for (int b = in; b < beam - in; b++) {
                int px = x + ux * k + vx * b, pz = z + uz * k + vz * b;
                boolean rim = b == in || b == beam - 1 - in || k == 0 || k == len - 1 || (in > 0 && taper(k + 1, len, beam) > in);
                for (int y = ws - 3; y < ws; y++) plan.set(px, y, pz, "minecraft:black_concrete");
                plan.set(px, ws, pz, rim ? "minecraft:red_concrete" : "minecraft:black_concrete");
                plan.set(px, ws + 1, pz, "minecraft:black_concrete");
                plan.set(px, deck, pz, rim ? "minecraft:black_concrete" : "minecraft:spruce_planks");
                plan.set(px, deck + 1, pz, rim ? "minecraft:iron_bars" : "minecraft:air");
            }
        }
        // the superstructure aft (k 1..6), its bridge windows looking forward, the funnel on it
        for (int k = 1; k <= 6; k++)
            for (int b = 1; b <= beam - 2; b++)
                for (int y = deck + 1; y <= deck + 6; y++) {
                    int px = x + ux * k + vx * b, pz = z + uz * k + vz * b;
                    boolean wall = k == 1 || k == 6 || b == 1 || b == beam - 2;
                    String id = y == deck + 6 ? "minecraft:white_concrete" : !wall ? (y == deck + 3 ? "minecraft:white_concrete" : "minecraft:air")
                            : (y == deck + 5 && k == 6) || (y == deck + 2 && (b + k) % 2 == 0) ? "minecraft:glass" : "minecraft:white_concrete";
                    plan.set(px, y, pz, id);
                }
        for (int y = deck + 7; y <= deck + 10; y++) {
            String id = y == deck + 10 ? "minecraft:black_concrete" : "minecraft:red_concrete";
            plan.set(x + ux * 3 + vx * (beam / 2), y, z + uz * 3 + vz * (beam / 2), id);
            plan.set(x + ux * 4 + vx * (beam / 2), y, z + uz * 4 + vz * (beam / 2), id);
        }
        // the containers on the hatches (k 9..23), in blocks of 4 along, two tiers
        String[] colours = {"minecraft:red_concrete", "minecraft:blue_concrete", "minecraft:green_concrete", "minecraft:orange_concrete", "minecraft:light_gray_concrete", "minecraft:cyan_concrete", "minecraft:brown_concrete"};
        for (int k0 = 9; k0 + 3 <= len - 7; k0 += 5)
            for (int b0 = 1; b0 + 2 <= beam - 2; b0 += 4) {
                String col = colours[(int) Math.floorMod(seed * 31 + k0 * 7 + b0 * 13, (long) colours.length)];
                for (int k = k0; k < k0 + 4; k++) for (int b = b0; b < b0 + 3; b++) for (int y = deck + 1; y <= deck + 2; y++) plan.set(x + ux * k + vx * b, y, z + uz * k + vz * b, col);
            }
        // the mast forward, its light
        int mx = x + ux * (len - 6) + vx * (beam / 2), mz = z + uz * (len - 6) + vz * (beam / 2);
        for (int y = deck + 1; y <= deck + 6; y++) plan.set(mx, y, mz, "minecraft:spruce_fence");
        plan.set(mx, deck + 7, mz, "minecraft:lantern[hanging=false]");
    }

    /** A harbour light on (x, z) at level lev: a white column 4 high, its lantern room red or green, a light on top. */
    static void light(CityPlan plan, int x, int z, int lev, boolean red) {
        for (int y = lev + 1; y <= lev + 4; y++) plan.set(x, y, z, y == lev + 3 ? (red ? "minecraft:red_concrete" : "minecraft:lime_concrete") : "minecraft:white_concrete");
        plan.set(x, lev + 5, z, red ? "minecraft:red_stained_glass" : "minecraft:lime_stained_glass");
        plan.set(x, lev + 6, z, "minecraft:lantern[hanging=false]");
    }

    /** A stack of containers 5 along u, 2 across v, {@code tiers} high, of one colour, from (x, z) at level lev. */
    static void containers(CityPlan plan, int x, int z, int ux, int uz, int vx, int vz, int lev, int tiers, long seed) {
        String[] colours = {"minecraft:red_concrete", "minecraft:blue_concrete", "minecraft:green_concrete", "minecraft:orange_concrete", "minecraft:white_concrete", "minecraft:cyan_concrete", "minecraft:brown_concrete", "minecraft:gray_concrete"};
        for (int t = 0; t < tiers; t++) {
            String col = colours[(int) Math.floorMod(seed * 17 + t * 5 + x * 3 + z, (long) colours.length)];
            for (int u = 0; u < 5; u++) for (int v = 0; v < 2; v++) plan.set(x + ux * u + vx * v, lev + 1 + t, z + uz * u + vz * v, col);
        }
    }

    /**
     * CITY-29: a small boat in a marina's slip, 5 along u from (x, z) (its stern at u 0, its bow at u 4) and 2 across v, on water
     * whose surface is {@code ws}: a white hull a block into the water, a deck of planks under a white rim; a sailing yacht (a
     * mast, a mainsail behind it and a jib before it) or a motor boat (a cabin, its windscreen forward, a white roof).
     */
    static void boat(CityPlan plan, int x, int z, int ux, int uz, int vx, int vz, int ws, boolean sail) {
        for (int k = 0; k < 5; k++)
            for (int b = 0; b < 2; b++) {
                int px = x + ux * k + vx * b, pz = z + uz * k + vz * b;
                plan.set(px, ws - 1, pz, "minecraft:white_concrete");
                plan.set(px, ws, pz, k == 4 ? "minecraft:light_blue_concrete" : "minecraft:white_concrete");
                plan.set(px, ws + 1, pz, k == 0 || k == 4 ? "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]" : "minecraft:spruce_slab[type=bottom,waterlogged=false]");
            }
        if (sail) {
            int mx = x + ux * 2, mz = z + uz * 2;
            for (int y = ws + 1; y <= ws + 6; y++) plan.set(mx, y, mz, "minecraft:spruce_fence[east=false,north=false,south=false,waterlogged=false,west=false]");
            for (int y = ws + 2; y <= ws + 5; y++) plan.set(x + ux, y, z + uz, "minecraft:white_wool");   // the mainsail, abaft the mast
            for (int y = ws + 2; y <= ws + 3; y++) plan.set(x + ux * 3, y, z + uz * 3, "minecraft:white_wool");   // the jib
            return;
        }
        for (int k = 1; k <= 2; k++)
            for (int b = 0; b < 2; b++) {
                int px = x + ux * k + vx * b, pz = z + uz * k + vz * b;
                plan.set(px, ws + 2, pz, k == 2 ? "minecraft:glass" : "minecraft:white_concrete");
                plan.set(px, ws + 3, pz, "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
            }
    }
}
