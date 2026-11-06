package com.yourname.radaraddon.campaign.city;

/**
 * CITY-25 (user 11-05 "城内街道还需要一部分的防空建筑 比如说防空炮阵地 使用cbc的大炮装饰 还要加上沙袋掩体之类的", then "这个阵地太粗糙了
 * 多点细节"): the capital's anti-aircraft positions beside its streets, after the German flak sites of the war - a round gun pit
 * with a timber revetment inside, a sandbag wall and an earth bank outside, a way in from the street - the guns of Create Big
 * Cannons parts (decoration only: never assembled, no ammunition; vanilla stand-ins in CityBlocks without the mod):
 * <ul>
 * <li>{@link #HEAVY} (an 8.8 cm Flak in its pit, 13 across): a concrete gun bed in an earth floor, duckboards round it; the
 * cruciform carriage (four outriggers on their feet), the gun on its mount pointing at the sky (quick-firing breech, chamber, four
 * barrel sections), a steel shield, the layer's and the trainer's seats; the revetment of planks between posts with four
 * ammunition niches, a shell in each; sandbags two and a half high; the bank planted with azalea for cover; ready rounds standing
 * and ammunition boxes at the back; duckboards out through the gap to the pavement;</li>
 * <li>{@link #LIGHT} (a 2 cm twin in its pit, 10 across): twin autocannons on their mounts (breech with its handle, recoil spring,
 * two barrel sections flanged at the muzzle), a shield before them, the gunner's seat, boxes of rounds and a spare barrel; a low
 * revetment, sandbags one and a half high, the bank outside.</li>
 * </ul>
 * Built round (cx, cz) on level {@code lev}; (fx, fz): the unit way toward the street (the gap in the walls faces it).
 */
final class CityFlak {
    private CityFlak() {
    }

    static final int HEAVY = 0, LIGHT = 1;
    static final String[] NAMES = {"heavy flak", "light flak"};
    /** The position's radius (its ground: within it of the middle), by kind. */
    static final double[] RADIUS = {6.5, 5.0};
    /** The rings out from the middle, by kind: the pit's floor ends, the revetment ends, the sandbags end (the bank beyond). */
    static final double[][] RINGS = {{3.4, 4.4, 5.4}, {2.4, 3.4, 4.4}};

    static final String SANDBAG = "minecraft:mud_bricks", SANDBAG_TOP = "minecraft:mud_brick_slab[type=bottom,waterlogged=false]",
            FLOOR = "minecraft:packed_mud", BED = "minecraft:gray_concrete", BOARDS = "minecraft:spruce_planks",
            POST = "minecraft:stripped_spruce_log[axis=y]", BANK = "minecraft:grass_block[snowy=false]",
            SHELL = "minecraft:lightning_rod[facing=%s,powered=false,waterlogged=false]", BOX = "minecraft:barrel[facing=up,open=false]",
            ARM = "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]", FOOT = "minecraft:heavy_weighted_pressure_plate[power=0]",
            SHIELD = "minecraft:iron_trapdoor[facing=%s,half=bottom,open=true,powered=false,waterlogged=false]",
            SEAT = "minecraft:spruce_stairs[facing=%s,half=bottom,shape=straight,waterlogged=false]",
            BUSH = "minecraft:azalea", RACK = "minecraft:spruce_slab[type=bottom,waterlogged=false]";
    static final String MOUNT = "createbigcannons:cannon_mount[assembly_powered=false,facing=%s,fire_powered=false,vertical_direction=down]",   // down: an upright mount (TK-013; up hangs it upside down)
            QF_BREECH = "createbigcannons:steel_quickfiring_breech[axis_along_first=false,facing=up]",
            CHAMBER = "createbigcannons:steel_cannon_chamber[facing=up]", BARREL = "createbigcannons:steel_cannon_barrel[facing=up]",
            AC_BREECH = "createbigcannons:steel_autocannon_breech[facing=up,handle=true]", AC_SPRING = "createbigcannons:steel_autocannon_recoil_spring[facing=up]",
            AC_BARREL = "createbigcannons:steel_autocannon_barrel[assembled=false,end=nothing,facing=up]",
            AC_MUZZLE = "createbigcannons:steel_autocannon_barrel[assembled=false,end=flanged,facing=up]";

    /** The angle (degrees, -180..180) of (dx, dz) from the way to the street (fx, fz). */
    static double rel(double dx, double dz, double fx, double fz) {
        return Math.toDegrees(Math.atan2(fx * dz - fz * dx, fx * dx + fz * dz));
    }

    /** The gap in the walls toward the street. */
    static boolean opening(double dx, double dz, double fx, double fz) {
        return Math.hypot(dx, dz) > 0 && Math.abs(rel(dx, dz, fx, fz)) < 24;
    }

    /** The compass word of a direction (the larger part of it). */
    static String compass(double dx, double dz) {
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? "east" : "west") : (dz >= 0 ? "south" : "north");
    }

    /** The way in on the compass {ax, az} and across it {px, pz} (a light pair stands side by side across it). */
    static int[] axes(double fx, double fz) {
        int px = (int) Math.round(-fz), pz = (int) Math.round(fx);
        int ax = (int) Math.round(fx), az = (int) Math.round(fz);
        if (Math.abs(ax) + Math.abs(az) != 1) { if (Math.abs(fx) >= Math.abs(fz)) az = 0; else ax = 0; }
        if (Math.abs(px) + Math.abs(pz) != 1) { px = -az; pz = ax; }
        return new int[]{ax, az, px, pz};
    }

    /** The barrels' top block of a heavy gun / a light pair, by kind (above the mount on lev). */
    static final int[] TOP = {7, 5};

    /**
     * PL-016 S4a (user 11-06: the town's air defence fires shells made at the guns' muzzles, the guns never assembled): the muzzles of
     * a position built by {@link #build} on level lev - {x, y, z} the air block over each barrel's top, its sky open (the barrels
     * point straight up): one for a heavy gun, two for a light pair.
     */
    static int[][] muzzles(int kind, int cx, int cz, int lev, double fx, double fz) {
        int y = lev + TOP[kind] + 1;
        if (kind == HEAVY) return new int[][]{{cx, y, cz}};
        int[] a = axes(fx, fz);
        return new int[][]{{cx, y, cz}, {cx + a[2], y, cz + a[3]}};
    }

    /** Builds the position; returns {x, top of the gun, z} (the block the checks find standing). */
    static int[] build(int kind, CityPlan plan, int cx, int cz, int lev, double fx, double fz) {
        double r = RADIUS[kind];
        double[] ring = RINGS[kind];
        boolean heavy = kind == HEAVY;
        int n = (int) Math.ceil(r);
        String toward = compass(fx, fz), away = compass(-fx, -fz);
        // the pit, its walls and bank, ring by ring
        for (int x = cx - n; x <= cx + n; x++)
            for (int z = cz - n; z <= cz + n; z++) {
                double dx = x - cx, dz = z - cz, d = Math.hypot(dx, dz);
                if (d > r) continue;
                boolean gap = opening(dx, dz, fx, fz);
                double a = rel(dx, dz, fx, fz);
                if (d < ring[0]) plan.set(x, lev, z, d <= 1.5 ? BED : heavy && d >= ring[0] - 1 ? BOARDS : FLOOR);
                else if (gap) plan.set(x, lev, z, BOARDS);                            // duckboards out to the pavement
                else if (d < ring[1]) {                                               // the revetment: planks between posts
                    boolean post = Math.floorMod((int) Math.round((a + 180) / 30), 2) == 0;
                    plan.set(x, lev, z, BOARDS);
                    for (int k = 1; k <= (heavy ? 2 : 1); k++) plan.set(x, lev + k, z, post ? POST : BOARDS);
                    if (heavy && post) plan.set(x, lev + 3, z, SANDBAG_TOP);
                } else if (d < ring[2]) {                                             // the sandbags
                    plan.set(x, lev, z, FLOOR);
                    plan.set(x, lev + 1, z, SANDBAG);
                    if (heavy) { plan.set(x, lev + 2, z, SANDBAG); plan.set(x, lev + 3, z, SANDBAG_TOP); }
                    else plan.set(x, lev + 2, z, SANDBAG_TOP);
                } else {                                                              // the earth bank against them
                    plan.set(x, lev, z, "minecraft:dirt");
                    if (d < ring[2] + 0.8) {
                        plan.set(x, lev + 1, z, BANK);
                        if (Math.floorMod(x * 7 + z * 13, 5) == 0) plan.set(x, lev + 2, z, BUSH);   // azalea for cover
                    } else plan.set(x, lev, z, BANK);
                }
            }
        int[] axes = axes(fx, fz);
        int ax = axes[0], az = axes[1], px = axes[2], pz = axes[3];                  // toward the way in on the compass, across it
        int top;
        if (heavy) {
            // the cruciform carriage: four outriggers on their feet
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                plan.set(cx + o[0], lev + 1, cz + o[1], ARM);
                plan.set(cx + 2 * o[0], lev + 1, cz + 2 * o[1], FOOT);
            }
            plan.set(cx, lev + 1, cz, String.format(MOUNT, toward));
            plan.set(cx, lev + 2, cz, QF_BREECH);
            plan.set(cx, lev + 3, cz, CHAMBER);
            for (int k = 4; k <= 7; k++) plan.set(cx, lev + k, cz, BARREL);
            top = lev + TOP[HEAVY];
            // the shield before the breech, the layer's and trainer's seats behind it
            for (int s = -1; s <= 1; s++) for (int k = 2; k <= 3; k++) plan.set(cx + ax + px * s, lev + k, cz + az + pz * s, String.format(SHIELD, toward));
            for (int s = -1; s <= 1; s += 2) plan.set(cx - ax + px * s, lev + 1, cz - az + pz * s, String.format(SEAT, away));
            // ammunition niches in the revetment, a shell in each; ready rounds and boxes at the back
            for (double deg : new double[]{-75, 75, -115, 115}) {
                double t = Math.atan2(fz, fx) + Math.toRadians(deg);
                int x = (int) Math.round(cx + Math.cos(t) * (ring[0] + 0.4)), z = (int) Math.round(cz + Math.sin(t) * (ring[0] + 0.4));
                plan.set(x, lev + 1, z, String.format(SHELL, compass(x - cx, z - cz)));
            }
            int bx = cx - ax * 3, bz = cz - az * 3;
            plan.set(bx, lev + 1, bz, BOX);
            plan.set(bx + px, lev + 1, bz + pz, BOX);
            plan.set(bx - px, lev + 1, bz - pz, RACK);
            plan.set(bx - px * 2 + ax, lev + 1, bz - pz * 2 + az, String.format(SHELL, "up"));
            plan.set(bx + px * 2 + ax, lev + 1, bz + pz * 2 + az, String.format(SHELL, "up"));
        } else {
            // twin autocannons side by side across the way in, each on its own mount; the shield before them, the seat behind
            for (int[] c : new int[][]{{cx, cz}, {cx + px, cz + pz}}) {
                plan.set(c[0], lev + 1, c[1], String.format(MOUNT, toward));
                plan.set(c[0], lev + 2, c[1], AC_BREECH);
                plan.set(c[0], lev + 3, c[1], AC_SPRING);
                plan.set(c[0], lev + 4, c[1], AC_BARREL);
                plan.set(c[0], lev + 5, c[1], AC_MUZZLE);
                plan.set(c[0] + ax, lev + 2, c[1] + az, String.format(SHIELD, toward));
            }
            top = lev + TOP[LIGHT];
            plan.set(cx - ax, lev + 1, cz - az, String.format(SEAT, away));
            plan.set(cx - ax * 2 - px, lev + 1, cz - az * 2 - pz, BOX);
            plan.set(cx - ax * 2, lev + 1, cz - az * 2, BOX);
            plan.set(cx - ax + px * 2, lev + 1, cz - az + pz * 2, String.format(SHELL, compass(ax, az)));   // a spare barrel on the floor
        }
        return new int[]{cx, top, cz};
    }
}
