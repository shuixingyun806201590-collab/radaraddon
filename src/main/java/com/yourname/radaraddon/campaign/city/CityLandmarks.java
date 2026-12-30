package com.yourname.radaraddon.campaign.city;

import java.util.Set;

/**
 * CITY-11 signature landmarks, each standing 40 and more over its town so it shows from afar and a traveller knows the town by
 * its skyline: a town tower with its spire (stadstoren), a lighthouse, a gasworks with its holder and chimney. Round and
 * octagonal plans, so they stand at any angle to the street; only the door carries a facing (the compass side toward the street).
 */
public final class CityLandmarks {
    private CityLandmarks() {
    }

    /** A single tower, independent of city plots, roads, garrisons and siege data. */
    public static CityPlan standalone(int x,int z,int floor,boolean coastal) {
        CityPlan plan=new CityPlan(x,z,5);
        Set<Long> cells=new java.util.LinkedHashSet<>();
        for(int i=x-5;i<=x+5;i++)for(int j=z-5;j<=z+5;j++)cells.add(CityPlan.cell(i,j));
        if(coastal)lighthouse(plan,cells,x+.5,z+.5,floor,0,x,z+3);
        else spire(plan,cells,x+.5,z+.5,floor,0,x,z+4,
                "minecraft:bricks","minecraft:stone_bricks","minecraft:deepslate_tiles");
        return plan;
    }

    static double oct(double dx, double dz) {
        dx = Math.abs(dx); dz = Math.abs(dz);
        return Math.max(Math.max(dx, dz), (dx + dz) / 1.3);
    }

    /**
     * CITY-12 (user 11-03 "继续多样化升级"): town tower designs - the octagonal spire, the stacked lantern of Holland
     * (Westertoren), the bell-shaped helmet (klokvormige spits), the Frisian saddleback (zadeldak) - and lighthouse designs -
     * round banded red and white, square white with a red lantern, cast iron painted red (Lange Jaap). Each fits the same round
     * site as the spire / the round lighthouse, so the town's layout is the same whichever it gets.
     */
    static final String[] TOWERS = {"spits", "lantaarn", "koepel", "zadeldak"}, LIGHTS = {"roodwit", "vierkant", "gietijzer"};
    static final int SPITS = 0, LANTAARN = 1, KOEPEL = 2, ZADELDAK = 3, ROODWIT = 0, VIERKANT = 1, GIETIJZER = 2;

    /** Its door's radius: the door stands this less 0.5 from the middle, in the wall. */
    static double towerBody(int design) {
        return design == SPITS ? 4.4 : 3.4;
    }

    static double lightBody(int design) {
        return design == VIERKANT ? 3.4 : 3.2;
    }

    /** Builds a town tower of a design; returns its height over the floor. */
    static int tower(int design, CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, String wall, String trim, String roof) {
        switch (design) {
            case LANTAARN: return lantaarn(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, wall, trim);
            case KOEPEL: return koepel(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, wall, trim);
            case ZADELDAK: return zadeldak(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, wall, trim, roof);
            default: return spire(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, wall, trim, roof);
        }
    }

    static int light(int design, CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        switch (design) {
            case VIERKANT: return lightSquare(plan, cells, cx0, cz0, floor, facing, doorX, doorZ);
            case GIETIJZER: return lightIron(plan, cells, cx0, cz0, floor, facing, doorX, doorZ);
            default: return lighthouse(plan, cells, cx0, cz0, floor, facing, doorX, doorZ);
        }
    }

    /** A square shaft 7 across (half 3.4, within the round site), 1 thick: trim bands every {@code band}, tall windows on the axes, floors inside. Null above it or outside. */
    private static String shaft(double dx, double dz, int y, int top, int band, boolean door, int facing, String wall, String trim) {
        double ch = Math.max(Math.abs(dx), Math.abs(dz));
        boolean axis = Math.abs(dx) < 0.9 || Math.abs(dz) < 0.9, corner = Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.0;
        if (y > top || ch > 3.4) return null;
        if (ch <= 2.4) return y == top || y % band == band - 1 ? "minecraft:spruce_planks" : CityPlan.AIR;
        if (door && y <= 1) return door(facing, y);
        if (y == top || y % band == 0) return trim;
        if (axis && y % band >= band / 2 - 1 && y % band <= band / 2 + 1 && y > 2) return "minecraft:glass";
        return y < 2 ? "minecraft:stone_bricks" : corner && y % 2 == 0 ? trim : wall;
    }

    private static void finial(CityPlan plan, double cx0, double cz0, int y, String metal) {
        int tx = (int) Math.floor(cx0), tz = (int) Math.floor(cz0);
        plan.set(tx, y, tz, metal);
        plan.set(tx, y + 1, tz, "minecraft:gold_block");
        plan.set(tx, y + 2, tz, "minecraft:lightning_rod[facing=up]");
    }

    /** The stacked lantern (Westertoren): a square brick shaft 26, a deck with a balustrade, two open octagonal lanterns one over the other, a copper cupola and gilt finial. */
    static int lantaarn(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, String wall, String trim) {
        int top = 26;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, ch = Math.max(Math.abs(dx), Math.abs(dz)), o = oct(dx, dz);
            boolean col = Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.0;
            if (ch > 3.4) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= top + 16; y++) {
                String id = shaft(dx, dz, y, top, 9, x == doorX && z == doorZ, facing, wall, trim);
                if (id == null) {
                    id = CityPlan.AIR;
                    if (y == top + 1 && ch > 2.9) id = col ? trim : (x + z) % 2 == 0 ? "minecraft:stone_brick_wall" : CityPlan.AIR;   // the balustrade
                    else if (y >= top + 1 && y <= top + 7 && o <= 2.6 && o > 1.6) id = y == top + 1 || y == top + 7 || col ? trim : CityPlan.AIR;   // the lower lantern: columns, open arches
                    else if (y == top + 7 && o <= 1.6) id = trim;
                    else if (y >= top + 8 && y <= top + 12 && o <= 1.8 && o > 0.8) id = y == top + 12 || col ? trim : CityPlan.AIR;   // the upper lantern
                    else if (y == top + 12 && o <= 0.8) id = trim;
                    else if (y >= top + 13 && y <= top + 14 && o <= 1.8 - (y - top - 13) * 0.7) id = "minecraft:waxed_oxidized_cut_copper";   // the cupola
                }
                plan.set(x, floor + y, z, id);
            }
        }
        finial(plan, cx0, cz0, floor + top + 15, "minecraft:waxed_oxidized_cut_copper");
        return top + 18;
    }

    /** The bell-shaped helmet: a square shaft 29, a parapet with corner pinnacles, an ogee copper helmet bulging over its foot, a lantern and gilt ball. */
    static int koepel(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, String wall, String trim) {
        int top = 29;
        double[] prof = {2.9, 3.2, 3.3, 3.2, 2.9, 2.5, 2.1, 1.7, 1.3, 1.0, 0.8};
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, ch = Math.max(Math.abs(dx), Math.abs(dz)), r = Math.hypot(dx, dz);
            boolean corner = Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.0;
            if (ch > 3.4) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= top + 16; y++) {
                String id = shaft(dx, dz, y, top, 10, x == doorX && z == doorZ, facing, wall, trim);
                if (id == null) {
                    id = CityPlan.AIR;
                    int k = y - top - 1;
                    if (ch > 2.9 && corner && (y == top + 1 || y == top + 2)) id = y == top + 1 ? trim : "minecraft:stone_brick_wall";   // corner pinnacles
                    else if (y == top + 1 && ch > 2.9) id = (x + z) % 2 == 0 ? "minecraft:stone_brick_wall" : CityPlan.AIR;
                    else if (k >= 0 && k < prof.length && r <= prof[k] && r > prof[k] - 1.15) id = "minecraft:waxed_oxidized_cut_copper";   // the helmet
                    else if (k >= 0 && k < prof.length && r <= prof[k] - 1.15) id = CityPlan.AIR;
                }
                plan.set(x, floor + y, z, id);
            }
        }
        int tx = (int) Math.floor(cx0), tz = (int) Math.floor(cz0), y0 = floor + top + 1 + prof.length;
        plan.set(tx, y0, tz, "minecraft:glass");
        finial(plan, cx0, cz0, y0 + 1, "minecraft:waxed_oxidized_cut_copper");
        return top + prof.length + 5;
    }

    /** The Frisian saddleback: a plain square shaft 31 with open louvres for the bells, a steep saddle roof between two gables, the gable toward the street, a vane at each end. */
    static int zadeldak(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, String wall, String trim, String roof) {
        int top = 31;
        boolean ridgeZ = facing == 0 || facing == 2;                         // the ridge runs toward the street: a gable faces it
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, ch = Math.max(Math.abs(dx), Math.abs(dz)), along = ridgeZ ? dz : dx, across = ridgeZ ? dx : dz;
            boolean axis = Math.abs(dx) < 0.9 || Math.abs(dz) < 0.9;
            if (ch > 3.4) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= top + 9; y++) {
                String id = shaft(dx, dz, y, top, 8, x == doorX && z == doorZ, facing, wall, trim);
                if (id != null && y >= top - 5 && y <= top - 2 && axis && ch > 2.4) id = CityPlan.AIR;   // the louvres
                if (id == null) {
                    id = CityPlan.AIR;
                    int k = y - top - 1;
                    double w = 3.4 - k * 0.5 + 0.1;
                    if (Math.abs(across) <= w && Math.abs(across) > w - 1.05) id = roof;                    // the roof's two slopes
                    else if (Math.abs(across) <= w && Math.abs(along) > 2.4) id = wall;                     // the gables
                }
                plan.set(x, floor + y, z, id);
            }
        }
        // the vanes over the gables' tips
        int tx = (int) Math.floor(cx0), tz = (int) Math.floor(cz0), yr = floor + top + 8;
        for (int s = -1; s <= 1; s += 2) {
            int vx = ridgeZ ? tx : (int) Math.floor(cx0 + s * 2.9), vz = ridgeZ ? (int) Math.floor(cz0 + s * 2.9) : tz;
            plan.set(vx, yr, vz, "minecraft:lightning_rod[facing=up]");
        }
        return top + 11;
    }

    /** A square lighthouse: a white shaft 30 with quoins, a gallery with a railing, a glazed lantern on red corner posts under a red roof. */
    static int lightSquare(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        int top = 30;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, ch = Math.max(Math.abs(dx), Math.abs(dz));
            boolean corner = Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.0;
            if (ch > 4.4) continue;
            if (ch <= 3.4) plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= top + 9; y++) {
                String id = ch <= 3.4 ? shaft(dx, dz, y, top, 8, x == doorX && z == doorZ, facing, "minecraft:white_concrete", "minecraft:smooth_quartz") : null;
                if (id != null && y > 1 && ch > 2.4 && corner) id = "minecraft:smooth_quartz";
                if (id == null) {
                    id = CityPlan.AIR;
                    if (y == top + 1 && ch <= 4.4) id = "minecraft:smooth_stone";                              // the gallery
                    else if (y == top + 2 && ch > 3.9) id = "minecraft:iron_bars";
                    else if (y >= top + 2 && y <= top + 5 && ch <= 2.4) id = ch > 1.4 ? (corner ? "minecraft:red_concrete" : "minecraft:glass") : ch < 0.8 && y <= top + 4 ? "minecraft:sea_lantern" : CityPlan.AIR;
                    else if (y == top + 6 && ch <= 2.4) id = "minecraft:red_concrete";
                    else if (y == top + 7 && ch <= 1.4) id = "minecraft:red_concrete";
                }
                plan.set(x, floor + y, z, id);
            }
        }
        plan.set((int) Math.floor(cx0), floor + top + 8, (int) Math.floor(cz0), "minecraft:lightning_rod[facing=up]");
        return top + 10;
    }

    /** A cast-iron lighthouse (Lange Jaap): a round shaft 32 tapering upward, red plates with darker joints, a gallery, a lantern, a black dome. */
    static int lightIron(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        int top = 32;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, r = Math.hypot(dx, dz);
            boolean axis = Math.abs(dx) < 0.9 || Math.abs(dz) < 0.9;
            if (r > 4.0) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= top + 7; y++) {
                double rr = 3.3 - y * 0.03;
                String id = CityPlan.AIR;
                if (y <= top && r <= rr && r > rr - 1.15) {
                    if (x == doorX && z == doorZ && y <= 1) id = door(facing, y);
                    else if (y < 2) id = "minecraft:stone_bricks";
                    else if (y % 10 == 5 && axis) id = "minecraft:glass";
                    else id = y % 6 == 0 ? "minecraft:red_nether_bricks" : "minecraft:red_concrete";
                } else if (y == top + 1 && r <= 3.9) id = r > 3.4 ? "minecraft:iron_bars" : "minecraft:polished_blackstone";   // the gallery
                else if (y == top + 2 && r > 3.4 && r <= 3.9) id = "minecraft:iron_bars";
                else if (y >= top + 2 && y <= top + 4 && r <= 2.0) id = r < 0.8 ? "minecraft:sea_lantern" : "minecraft:glass";   // the lantern
                else if (y == top + 5 && r <= 2.1) id = "minecraft:polished_blackstone";
                else if (y == top + 6 && r <= 1.1) id = "minecraft:polished_blackstone";
                plan.set(x, floor + y, z, id);
            }
        }
        plan.set((int) Math.floor(cx0), floor + top + 7, (int) Math.floor(cz0), "minecraft:lightning_rod[facing=up]");
        return top + 8;
    }

    static String door(int facing, int y) {
        return "minecraft:dark_oak_door[facing=" + CityAngled.DIRS[(facing + 2) % 4] + ",half=" + (y == 0 ? "lower" : "upper") + ",hinge=left,open=false]";
    }

    /**
     * A town tower: an octagonal shaft 30 high in the province's brick with stone bands and tall slit windows, an open belfry, a
     * parapet with corner pinnacles, an octagonal spire 22 high (slate, copper or lead by province) with a gilt vane. Returns its
     * height over the floor.
     */
    static int spire(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, String wall, String trim, String roof) {
        int tower = 30, spire = 22;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, o = oct(dx, dz);
            if (o > 4.6) continue;
            boolean axis = Math.abs(dx) < 0.9 || Math.abs(dz) < 0.9;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= tower + spire + 2; y++) {
                String id = CityPlan.AIR;
                if (y <= tower && o > 3.3) {
                    if (x == doorX && z == doorZ && y <= 1) id = door(facing, y);
                    else if (y == tower || y % 10 == 0) id = trim;
                    else if (y >= 24 && y <= 28 && axis) id = CityPlan.AIR;                              // the belfry's open arches
                    else if (axis && y % 10 >= 4 && y % 10 <= 7 && y < 24) id = "minecraft:glass";       // tall slit windows
                    else id = y < 2 ? "minecraft:stone_bricks" : wall;
                } else if (y <= tower && o <= 3.3 && y % 10 == 9) id = "minecraft:spruce_planks";        // floors inside
                else if (y == tower + 1 && o > 3.3) id = Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.2 ? trim : (x + z) % 2 == 0 ? "minecraft:stone_brick_wall" : CityPlan.AIR;   // parapet, corner pinnacles
                else if (y == tower + 2 && o > 3.3 && Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.2) id = "minecraft:stone_brick_wall";
                else if (y > tower) {
                    double rad = 3.3 * (1 - (y - tower - 1) / (double) spire);
                    if (o <= rad && o > rad - 1.4) id = roof;
                }
                plan.set(x, floor + y, z, id);
            }
        }
        int tx = (int) Math.floor(cx0), tz = (int) Math.floor(cz0), top = floor + tower + spire;
        plan.set(tx, top, tz, roof);
        plan.set(tx, top + 1, tz, "minecraft:gold_block");
        plan.set(tx, top + 2, tz, "minecraft:lightning_rod[facing=up]");
        return tower + spire + 3;
    }

    /** A lighthouse: a round tower 32 high banded red and white, a gallery, a glazed lantern round a light, a copper dome. */
    static int lighthouse(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        int tower = 32;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double r = Math.hypot(x + 0.5 - cx0, z + 0.5 - cz0);
            if (r > 4.7) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= tower + 7; y++) {
                String id = CityPlan.AIR;
                if (y <= tower && r <= 3.3 && r > 2.1) {
                    if (x == doorX && z == doorZ && y <= 1) id = door(facing, y);
                    else if (y < 3) id = "minecraft:stone_bricks";
                    else if (y % 8 == 4 && Math.floorMod(x + z, 3) == 0) id = "minecraft:glass";
                    else id = (y / 4) % 2 == 0 ? "minecraft:white_concrete" : "minecraft:red_concrete";
                } else if (y == tower + 1 && r <= 4.7) id = r > 4.0 ? "minecraft:iron_bars" : "minecraft:smooth_stone";     // the gallery
                else if (y == tower + 2 && r > 4.0 && r <= 4.7) id = "minecraft:iron_bars";
                else if (y >= tower + 2 && y <= tower + 4 && r <= 2.3) id = r < 0.8 ? "minecraft:sea_lantern" : "minecraft:glass";   // the lantern
                else if (y == tower + 5 && r <= 2.6) id = "minecraft:waxed_oxidized_cut_copper";
                else if (y == tower + 6 && r <= 1.3) id = "minecraft:waxed_oxidized_cut_copper";
                plan.set(x, floor + y, z, id);
            }
        }
        plan.set((int) Math.floor(cx0), floor + tower + 7, (int) Math.floor(cz0), "minecraft:lightning_rod[facing=up]");
        return tower + 8;
    }

    /**
     * A gasworks: a gas holder (a grey bell 16 high within a guide frame of iron columns and rings) and beside it the works'
     * brick chimney 46 high. (cx0, cz0) is the holder's middle; the chimney stands {@code chimX, chimZ} off it.
     */
    static int gasworks(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, int chimX, int chimZ) {
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, r = Math.hypot(dx, dz);
            plan.set(x, floor - 1, z, r <= 8.6 ? "minecraft:smooth_stone" : "minecraft:gravel");
            if (r > 9.2) continue;
            double ang = Math.toDegrees(Math.atan2(dz, dx)), toCol = Math.abs(Math.floorMod((long) Math.round(ang), 45L) - 22.5);
            for (int y = 0; y <= 21; y++) {
                String id = CityPlan.AIR;
                boolean frame = r > 8.0 && r <= 9.2;
                if (frame && toCol > 19) id = "minecraft:polished_blackstone_wall";                     // the guide columns
                else if (frame && (y == 7 || y == 14 || y == 21)) id = "minecraft:iron_bars";           // the guide rings
                else if (r <= 7.4 && r > 6.2 && y <= 16) id = x == doorX && z == doorZ && y <= 1 ? door(facing, y) : y % 4 == 0 ? "minecraft:gray_concrete" : "minecraft:light_gray_concrete";
                else if (r <= 7.4 && y == 17) id = "minecraft:light_gray_concrete";                    // the crown
                else if (r <= 4.5 && y == 18) id = "minecraft:smooth_stone_slab[type=bottom]";
                plan.set(x, floor + y, z, id);
            }
        }
        // the chimney: 3 by 3 of brick, stone bands, a corbelled top
        int bx = (int) Math.floor(cx0) + chimX, bz = (int) Math.floor(cz0) + chimZ;
        for (int i = -1; i <= 1; i++)
            for (int j = -1; j <= 1; j++) {
                plan.set(bx + i, floor - 1, bz + j, "minecraft:stone_bricks");
                for (int y = 0; y <= 46; y++) plan.set(bx + i, floor + y, bz + j, i == 0 && j == 0 && y > 0 ? CityPlan.AIR : y % 12 == 0 || y >= 45 ? "minecraft:stone_bricks" : "minecraft:bricks");
            }
        return 47;
    }
}
