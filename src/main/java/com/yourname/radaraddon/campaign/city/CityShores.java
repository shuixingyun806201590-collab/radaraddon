package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntBinaryOperator;
import java.util.function.LongPredicate;

/**
 * CITY-26 (user 11-05 "有河有水你直接搭桥就是了 和巴黎市区的塞纳河一样 城市和河流完美结合 如果是湖泊的话也就是围起来加上栏杆罢了"):
 * the town's water given a stone edge, as the quais of the Seine: every free column of the shore (dry, beside open water, not
 * already a street, a bridge, a quay, a house or another work) becomes the embankment - masonry from two below the water's surface
 * up to the bank (mossy at the water), the bank at least one over the water, a stone parapet on it with a lamp every few blocks -
 * and the free ground behind it, two deep, is paved as the promenade along it.
 */
final class CityShores {
    private CityShores() {
    }

    static final String WALL = "minecraft:stone_bricks", WET_WALL = "minecraft:mossy_stone_bricks", PARAPET = "minecraft:stone_brick_wall",
            WALK = "minecraft:polished_andesite", WALK2 = "minecraft:stone_bricks", LAMP = "minecraft:lantern[hanging=false]";

    /** What the planner tells the embankment about a column. */
    interface Ground {
        /** The top of the ground as planned (a street's or lot's level, the slope's, else the graded ground). */
        int level(int x, int z);

        /** Open water here (a river, a lake, the sea - not a puddle the town builds over). */
        boolean water(int x, int z);

        /** The water's surface in a column of open water. */
        int surface(int x, int z);

        /** A column the embankment may take: inside the town, dry, nothing built or set aside on it. */
        boolean free(int x, int z);

        /** The level is set (the planner's ground map). */
        void set(int x, int z, int level);
    }

    /**
     * Builds the embankment over the square [x0, x1] x [z0, z1]; returns the shore columns walled (the parapet's), the promenade's
     * columns added to {@code walk}.
     */
    static Set<Long> build(CityPlan plan, Ground gr, int x0, int z0, int x1, int z1, Set<Long> walk) {
        Set<Long> bank = new HashSet<>();
        java.util.Map<Long, Integer> top = new java.util.HashMap<>();
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                if (gr.water(x, z) || !gr.free(x, z)) continue;
                int w = Integer.MIN_VALUE;
                for (int[] d : CityAngled.STEP) if (gr.water(x + d[0], z + d[1])) w = Math.max(w, gr.surface(x + d[0], z + d[1]));
                if (w == Integer.MIN_VALUE) continue;
                long c = CityPlan.cell(x, z);
                bank.add(c);
                top.put(c, Math.max(gr.level(x, z), w + 1));
                // the masonry face down into the water's edge, from two under its surface
                int t = top.get(c);
                for (int y = w - 2; y < t; y++) plan.set(x, y, z, y <= w + 1 ? WET_WALL : WALL);
            }
        for (long c : bank) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), t = top.get(c);
            plan.set(x, t, z, WALL);
            gr.set(x, z, t);
            boolean lamp = Math.floorMod(x * 3 + z * 5, 11) == 0;
            plan.set(x, t + 1, z, lamp ? WALL : PARAPET);
            if (lamp) plan.set(x, t + 2, z, LAMP);
            for (int y = t + 2 + (lamp ? 1 : 0); y <= t + 4; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, CityPlan.AIR);
            plan.embankment.add(c);
        }
        // the promenade: the free ground behind the parapet, two deep, paved at its own level (a step at most from the bank)
        Set<Long> ring = new HashSet<>(bank);
        for (int k = 0; k < 2; k++) {
            Set<Long> next = new HashSet<>();
            for (long c : ring)
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = CityPlan.cellX(c) + d[0], z = CityPlan.cellZ(c) + d[1];
                    long m = CityPlan.cell(x, z);
                    if (bank.contains(m) || walk.contains(m) || gr.water(x, z) || !gr.free(x, z)) continue;
                    int l = gr.level(x, z), from = top.containsKey(c) ? top.get(c) : gr.level(CityPlan.cellX(c), CityPlan.cellZ(c));
                    if (Math.abs(l - from) > 1) continue;
                    plan.set(x, l, z, Math.floorMod(x + z, 2) == 0 ? WALK : WALK2);
                    for (int y = l + 1; y <= l + 3; y++) if (plan.get(x, y, z) == null) plan.set(x, y, z, CityPlan.AIR);
                    gr.set(x, z, l);
                    walk.add(m);
                    next.add(m);
                }
            ring = next;
        }
        return bank;
    }
}
