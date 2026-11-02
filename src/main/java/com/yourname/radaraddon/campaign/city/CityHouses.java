package com.yourname.radaraddon.campaign.city;

import java.util.Random;

/**
 * CITY-1 house types, built in a lot's local frame: u along the street (0..w-1), v from the front (0, door side) to the back, y up
 * from the floor (feet level). Six types: row house (gable roof), townhouse (flat roof, parapet), shop (glazed ground floor,
 * sign band), warehouse (tall hall), apartment block (four storeys) and the clock tower by the square. Every house is hollow,
 * floored per storey, windowed, with one door in the middle of its front.
 */
final class CityHouses {
    private CityHouses() {}

    static final String ROW = "row", TOWN = "townhouse", SHOP = "shop", HALL = "warehouse", FLATS = "apartment", TOWER = "tower";
    private static final String[] NAMES = {"north", "east", "south", "west"};
    private static final String[] WALLS = {"minecraft:bricks", "minecraft:stone_bricks", "minecraft:white_terracotta", "minecraft:light_gray_terracotta", "minecraft:spruce_planks", "minecraft:mud_bricks"};
    private static final String[] ROOFS = {"minecraft:dark_oak_stairs", "minecraft:spruce_stairs", "minecraft:deepslate_tile_stairs", "minecraft:brick_stairs"};
    private static final String[] TRIMS = {"minecraft:dark_oak_log[axis=y]", "minecraft:stripped_spruce_log[axis=y]", "minecraft:polished_andesite", "minecraft:stone_bricks"};
    private static final String[] BANDS = {"minecraft:red_wool", "minecraft:blue_wool", "minecraft:green_wool", "minecraft:yellow_wool"};

    /** Types built wall to wall in a terrace (CITY-4 density). */
    static boolean terrace(String type) {
        return type.equals(ROW) || type.equals(TOWN) || type.equals(SHOP);
    }

    static String pick(Random r, boolean main, boolean nearCentre, boolean byPlaza) {
        double x = r.nextDouble();
        if (byPlaza && x < 0.12) return TOWER;
        if (nearCentre) return x < 0.35 ? SHOP : x < 0.6 ? TOWN : x < 0.85 ? FLATS : ROW;
        if (main) return x < 0.3 ? SHOP : x < 0.6 ? ROW : x < 0.8 ? TOWN : HALL;
        return x < 0.55 ? ROW : x < 0.75 ? TOWN : HALL;
    }

    static int width(String type, Random r) {
        switch (type) {
            case TOWER: return 7;
            case HALL: return 11 + r.nextInt(3);
            case FLATS: return 9 + r.nextInt(3);
            default: return 7 + r.nextInt(3);
        }
    }

    static int depth(String type, Random r) {
        switch (type) {
            case TOWER: return 7;
            case HALL: return 12 + r.nextInt(3);
            case FLATS: return 9 + r.nextInt(2);
            default: return 8 + r.nextInt(3);
        }
    }

    /** {door x, door z, outside x, outside z}: the door in the middle of the front (the back with the test mutation). */
    static int[] door(int[] rect, int facing, boolean back) {
        Local l = new Local(rect, facing, 0);
        int u = l.w / 2, v = back ? l.d - 1 : 0, o = back ? l.d : -1;
        return new int[]{l.x(u, v), l.z(u, v), l.x(u, o), l.z(u, o)};
    }

    /** Builds the house and returns its height above the floor. */
    static int build(CityPlan plan, String type, int[] rect, int floor, int facing, Random r, boolean doorBack) {
        Local l = new Local(rect, facing, floor);
        String wall = WALLS[r.nextInt(WALLS.length)], roof = ROOFS[r.nextInt(ROOFS.length)], trim = TRIMS[r.nextInt(TRIMS.length)];
        int storeys, top;
        switch (type) {
            case TOWER: {
                wall = "minecraft:stone_bricks"; trim = "minecraft:polished_andesite";
                top = 20;
                shell(plan, l, top, 4, wall, trim, "minecraft:spruce_planks", false);
                for (int u = 1; u < l.w - 1; u += 2) { l.set(plan, u, top - 3, 0, CityPlan.AIR); l.set(plan, u, top - 3, l.d - 1, CityPlan.AIR); l.set(plan, 0, top - 3, u, CityPlan.AIR); l.set(plan, l.w - 1, top - 3, u, CityPlan.AIR); }
                l.set(plan, l.w / 2, top - 2, l.d / 2, "minecraft:bell[attachment=ceiling,facing=" + l.name(0) + "]");
                l.set(plan, l.w / 2, top - 1, l.d / 2, "minecraft:spruce_planks");
                for (int k = 0; k <= l.w / 2; k++)                         // a stepped pyramid roof
                    for (int u = k; u < l.w - k; u++) for (int v = k; v < l.d - k; v++)
                        l.set(plan, u, top + k, v, (u == k || u == l.w - 1 - k || v == k || v == l.d - 1 - k) ? "minecraft:deepslate_tiles" : CityPlan.AIR);
                l.set(plan, 1, top - 6, 0, "minecraft:white_concrete");      // the clock face
                l.set(plan, l.w - 2, top - 6, 0, "minecraft:white_concrete");
                break;
            }
            case HALL: {
                wall = "minecraft:oak_planks"; trim = "minecraft:stripped_oak_log[axis=y]";
                top = 7;
                shell(plan, l, top, 7, wall, trim, "minecraft:smooth_stone", false);
                for (int u = 0; u < l.w; u++) for (int v = 0; v < l.d; v++) if (l.edge(u, v)) l.set(plan, u, 0, v, "minecraft:cobblestone");
                gable(plan, l, top, roof, wall);
                break;
            }
            case FLATS: {
                wall = r.nextBoolean() ? "minecraft:bricks" : "minecraft:polished_andesite";
                storeys = 4; top = storeys * 4;
                shell(plan, l, top, 4, wall, "minecraft:stone_bricks", "minecraft:spruce_planks", false);
                flat(plan, l, top, wall);
                break;
            }
            case TOWN: {
                storeys = 3; top = storeys * 4;
                shell(plan, l, top, 4, wall, trim, "minecraft:spruce_planks", false);
                flat(plan, l, top, wall);
                break;
            }
            case SHOP: {
                storeys = 2; top = storeys * 4;
                shell(plan, l, top, 4, wall, trim, "minecraft:oak_planks", true);
                String band = BANDS[r.nextInt(BANDS.length)];
                for (int u = 1; u < l.w - 1; u++) l.set(plan, u, 3, 0, band);
                gable(plan, l, top, roof, wall);
                break;
            }
            default: {
                storeys = 2 + r.nextInt(2); top = storeys * 4;
                shell(plan, l, top, 4, wall, trim, "minecraft:spruce_planks", false);
                gable(plan, l, top, roof, wall);
            }
        }
        int du = l.w / 2, dv = doorBack ? l.d - 1 : 0;
        String face = l.name(doorBack ? 2 : 0);
        l.set(plan, du, 0, dv, "minecraft:oak_door[facing=" + face + ",half=lower,hinge=left,open=false]");
        l.set(plan, du, 1, dv, "minecraft:oak_door[facing=" + face + ",half=upper,hinge=left,open=false]");
        l.set(plan, du, -1, dv, "minecraft:stone_bricks");    // threshold
        return top + (type.equals(TOWER) ? l.w / 2 + 1 : l.d / 2 + 1);
    }

    /** Walls (corner pillars of trim), hollow storeys with a floor every {@code storey} blocks, windows; glazed front with {@code shop}. */
    private static void shell(CityPlan plan, Local l, int top, int storey, String wall, String trim, String floorBlock, boolean shop) {
        for (int u = 0; u < l.w; u++)
            for (int v = 0; v < l.d; v++) {
                boolean edge = l.edge(u, v), corner = (u == 0 || u == l.w - 1) && (v == 0 || v == l.d - 1);
                l.set(plan, u, -1, v, edge ? "minecraft:stone_bricks" : floorBlock);
                for (int y = 0; y < top; y++) {
                    if (!edge) { l.set(plan, u, y, v, y > 0 && y % storey == storey - 1 && y < top - 1 ? floorBlock : CityPlan.AIR); continue; }
                    if (corner) { l.set(plan, u, y, v, trim); continue; }
                    int k = y % storey;
                    boolean front = v == 0, row = front || v == l.d - 1, col = row ? u % 2 == 1 : v % 2 == 1;
                    boolean window = (k == 1 || k == 2) && col && y < top - 1;
                    if (shop && front && y < storey - 1 && y >= 0 && u > 0 && u < l.w - 1) window = y < 3;
                    l.set(plan, u, y, v, window ? "minecraft:glass_pane" : wall);
                }
            }
    }

    /** Gable roof with its ridge along the street: stairs climbing from front and back, gable ends walled, overhang of one. */
    private static void gable(CityPlan plan, Local l, int top, String stairs, String wall) {
        int half = (l.d + 1) / 2;
        for (int k = 0; k < half; k++) {
            int y = top + k, vf = k, vb = l.d - 1 - k;
            for (int u = -1; u <= l.w; u++) {
                // the overhang past the gable ends never reaches over a street (a street climbing past the house)
                if ((u < 0 || u >= l.w) && (plan.street.containsKey(CityPlan.cell(l.x(u, vf), l.z(u, vf))) || plan.street.containsKey(CityPlan.cell(l.x(u, vb), l.z(u, vb)))
                        || plan.lots.contains(CityPlan.cell(l.x(u, vf), l.z(u, vf))) || plan.lots.contains(CityPlan.cell(l.x(u, vb), l.z(u, vb))))) continue;   // nor over the terraced neighbour
                if (vf == vb) l.set(plan, u, y, vf, slabOf(stairs));
                else {
                    l.set(plan, u, y, vf, stairs + "[facing=" + l.name(2) + ",half=bottom,shape=straight]");
                    l.set(plan, u, y, vb, stairs + "[facing=" + l.name(0) + ",half=bottom,shape=straight]");
                }
            }
            for (int v = vf + 1; v < vb; v++) {            // gable ends walled, inside left open (the attic)
                l.set(plan, 0, y, v, wall);
                l.set(plan, l.w - 1, y, v, wall);
                for (int u = 1; u < l.w - 1; u++) l.set(plan, u, y, v, CityPlan.AIR);
            }
        }
    }

    private static String slabOf(String stairs) {
        String base = stairs.replace("_stairs", "");
        if (base.endsWith("dark_oak") || base.endsWith("spruce")) return base + "_slab[type=bottom]";
        if (base.endsWith("deepslate_tile")) return "minecraft:deepslate_tile_slab[type=bottom]";
        return "minecraft:brick_slab[type=bottom]";
    }

    /** Flat roof: smooth stone over the top storey, a parapet round the edge. */
    private static void flat(CityPlan plan, Local l, int top, String wall) {
        for (int u = 0; u < l.w; u++)
            for (int v = 0; v < l.d; v++) {
                l.set(plan, u, top, v, l.edge(u, v) ? wall : "minecraft:smooth_stone");
                if (l.edge(u, v)) l.set(plan, u, top + 1, v, "minecraft:stone_brick_wall");
            }
    }

    /** A lot's local frame. */
    static final class Local {
        final int[] r;
        final int facing, floor, w, d;

        Local(int[] rect, int facing, int floor) {
            this.r = rect;
            this.facing = facing;
            this.floor = floor;
            boolean alongX = facing == 0 || facing == 2;
            this.w = alongX ? rect[2] - rect[0] + 1 : rect[3] - rect[1] + 1;
            this.d = alongX ? rect[3] - rect[1] + 1 : rect[2] - rect[0] + 1;
        }

        int x(int u, int v) {
            switch (facing) {
                case 0: return r[0] + u;
                case 2: return r[2] - u;
                case 3: return r[0] + v;
                default: return r[2] - v;
            }
        }

        int z(int u, int v) {
            switch (facing) {
                case 0: return r[1] + v;
                case 2: return r[3] - v;
                case 3: return r[3] - u;
                default: return r[1] + u;
            }
        }

        boolean edge(int u, int v) {
            return u == 0 || v == 0 || u == w - 1 || v == d - 1;
        }

        /** World direction name of a local direction: 0 front (toward the street), 1 right (+u), 2 back, 3 left. */
        String name(int local) {
            int[] world = {facing, (facing + 1) % 4, (facing + 2) % 4, (facing + 3) % 4};
            // +u: N-facing lots run east, E-facing south, S-facing west, W-facing north: front + 1 in compass order
            return NAMES[world[local]];
        }

        void set(CityPlan plan, int u, int y, int v, String id) {
            plan.set(x(u, v), floor + y, z(u, v), id);
        }
    }
}
