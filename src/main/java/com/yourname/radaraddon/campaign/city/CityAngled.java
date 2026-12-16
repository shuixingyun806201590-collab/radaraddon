package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.Set;

/**
 * CITY-8 (user 11-03 "房子也最好改一下 学习一下那种mc斜着线不同角度的房子怎么建"): a house turned to its street at any angle, built
 * the way Minecraft builders build off the grid (Minecraft Wiki, Tutorial:Roof construction guidelines, "Angled buildings" and
 * "Roof pitch"):
 * <ul>
 * <li>the plan's edges drawn as stepped lines of whole blocks, each wall a closed ring of cells (every cell of the plan with a
 * side outside it), so no corner gap opens where the steps meet ("filler blocks close the holes");</li>
 * <li>roofs of whole blocks and slabs, not stairs ("non-axis-aligned buildings should use slabs or blocks for their roofs, as
 * stairs are often awkward to manage"): each column's roof stands at its height over the eaves, a bottom slab on top where the
 * height is half a block more; the pitch 2:1 (double blocks, 63.4 degrees: the steep Dutch roof) across a gabled house, 1:1
 * (45 degrees) along a deep one;</li>
 * <li>the facade's horizontal lines (plinth, string course at each floor, cornice) and the gable's slab coping, which read
 * straight at any angle, glass blocks in the stepped wall (a pane would bend round the steps), a trim sill and lintel at each
 * window; a stepped gable (trapgevel) to the street with a hoist beam at its top.</li>
 * </ul>
 * Only the door carries a facing: the compass side nearest the street, as every lot's door (CITY-6 gate). CITY-9 widens it to
 * nine gables and roofs, four ground floors, three lintels and nine palettes (see {@link Design}), and adds a tower mill and a
 * water tower on round plans.
 */
final class CityAngled {
    private CityAngled() {
    }

    /** A turned rectangle: its front-left corner (ox, oz), +u along the street (ux, uz), +v away from it (vx, vz), w by d. */
    static final class Frame {
        final double ox, oz, ux, uz, vx, vz;
        final int w, d;

        Frame(double ox, double oz, double ux, double uz, double vx, double vz, int w, int d) {
            this.ox = ox; this.oz = oz; this.ux = ux; this.uz = uz; this.vx = vx; this.vz = vz; this.w = w; this.d = d;
        }

        double u(int x, int z) {
            return (x + 0.5 - ox) * ux + (z + 0.5 - oz) * uz;
        }

        double v(int x, int z) {
            return (x + 0.5 - ox) * vx + (z + 0.5 - oz) * vz;
        }

        boolean in(int x, int z) {
            double a = u(x, z), b = v(x, z);
            return a >= 0 && a < w && b >= 0 && b < d;
        }

        /** The block columns whose centres lie in the rectangle. */
        Set<Long> cells() {
            Set<Long> out = new HashSet<>();
            collect(out::add);
            return out;
        }

        void collect(java.util.function.LongConsumer visitor) {
            double[] xs = {ox, ox + ux * w, ox + vx * d, ox + ux * w + vx * d}, zs = {oz, oz + uz * w, oz + vz * d, oz + uz * w + vz * d};
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            for (int k = 0; k < 4; k++) {
                x0 = Math.min(x0, (int) Math.floor(xs[k]) - 1); x1 = Math.max(x1, (int) Math.ceil(xs[k]) + 1);
                z0 = Math.min(z0, (int) Math.floor(zs[k]) - 1); z1 = Math.max(z1, (int) Math.ceil(zs[k]) + 1);
            }
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (in(x, z)) visitor.accept(CityPlan.cell(x, z));
        }
    }

    /**
     * CITY-9 (user 11-03 "继续升级 提高要求 需要更多多样化"): {name, wall, wall clumps, trim, trim slab, roof, roof slab, keystone} - the
     * CITY-7 palette widened: red brick with granite clumps or white stone, yellow brick, white and cream plaster, dark clinker
     * (red nether brick), grey stone, the white and grey of the 1930s, red brick under a red roof.
     */
    static final String[][] PALETTES = {
            {"brick", "minecraft:bricks", "minecraft:granite", "minecraft:smooth_sandstone", "minecraft:smooth_sandstone_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]", "minecraft:chiseled_sandstone"},
            {"brickwhite", "minecraft:bricks", "minecraft:granite", "minecraft:calcite", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:polished_blackstone_bricks", "minecraft:polished_blackstone_brick_slab[type=bottom]", "minecraft:chiseled_quartz_block"},
            {"yellow", "minecraft:end_stone_bricks", "minecraft:smooth_sandstone", "minecraft:smooth_sandstone", "minecraft:smooth_sandstone_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]", "minecraft:chiseled_sandstone"},
            {"plaster", "minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:polished_blackstone_bricks", "minecraft:polished_blackstone_brick_slab[type=bottom]", "minecraft:chiseled_quartz_block"},
            {"cream", "minecraft:white_terracotta", "minecraft:white_terracotta", "minecraft:calcite", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]", "minecraft:chiseled_quartz_block"},
            {"clinker", "minecraft:red_nether_bricks", "minecraft:nether_bricks", "minecraft:calcite", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]", "minecraft:chiseled_quartz_block"},
            {"stone", "minecraft:stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:smooth_stone", "minecraft:smooth_stone_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]", "minecraft:chiseled_stone_bricks"},
            {"modern", "minecraft:white_concrete", "minecraft:white_concrete", "minecraft:light_gray_concrete", "minecraft:smooth_stone_slab[type=bottom]", "minecraft:smooth_stone", "minecraft:smooth_stone_slab[type=bottom]", "minecraft:light_gray_concrete"},
            {"redroof", "minecraft:bricks", "minecraft:granite", "minecraft:calcite", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:red_nether_bricks", "minecraft:red_nether_brick_slab[type=bottom]", "minecraft:chiseled_quartz_block"},
    };

    /**
     * Roofs and gables. To the street (the ridge running back): stepped (trapgevel), spout (tuitgevel), neck (halsgevel), bell
     * (klokgevel), plain pointed. Along the street: cornice with a dormer (lijstgevel), hipped (schilddak), mansard, the flat roof
     * of the 1930s.
     */
    static final String[] ROOFS = {"step", "spout", "neck", "bell", "point", "cornice", "hipped", "mansard", "flat"};
    static final int STEPPED = 0, SPOUT = 1, NECK = 2, BELL = 3, POINT = 4, CORNICE = 5, HIPPED = 6, MANSARD = 7, FLAT = 8;
    /** Ground floors: a house door and windows, a shop (glass, sign band, striped awning), a warehouse's loading doors, a porch. */
    static final String[] GROUNDS = {"home", "shop", "loading", "porch"};
    static final int HOME = 0, SHOP = 1, LOADING = 2, PORCH = 3;
    static final String[] LINTELS = {"flat", "keystone", "plain"};
    static final String[] WOODS = {"spruce", "dark_oak", "jungle"};

    /** One house's design; its name is the house type ("angled:" + name), so the checks can count kinds. */
    static final class Design {
        final String type;
        final int palette, roof, ground, lintel, bay, floors, wood;

        Design(String type, int palette, int roof, int ground, int lintel, int bay, int floors, int wood) {
            this.type = type; this.palette = palette; this.roof = roof; this.ground = ground; this.lintel = lintel; this.bay = bay; this.floors = floors; this.wood = wood;
        }

        String name() {
            return type + "." + PALETTES[palette][0] + "." + ROOFS[roof] + "." + GROUNDS[ground] + "." + LINTELS[lintel] + "." + bay + "b." + floors + "f." + WOODS[wood];
        }

        boolean toStreet() {
            return roof <= POINT;
        }
    }

    static final String[] DIRS = {"north", "east", "south", "west"};
    static final int[][] STEP = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /** Eaves (cornice) height above the floor for this many storeys: 5 for the ground floor, 4 for each above (CITY-7). */
    static int eaves(int floors) {
        return 5 + 4 * (floors - 1) - 1;
    }

    /** Roof height over the eaves at (u, v): 2:1 across a gabled house, 1:1 along a cornice house, hips, a mansard's steep sides. */
    static double roofAt(Design dz, Frame f, double u, double v) {
        double cu = f.w / 2.0, cv = f.d / 2.0, edge = Math.min(Math.min(u, f.w - u), Math.min(v, f.d - v));
        switch (dz.roof) {
            case CORNICE: return cv - Math.abs(v - cv);
            case HIPPED: return edge;
            case MANSARD: return Math.min(edge * 2, 4);
            case FLAT: return 0;
            default: return (cu - Math.abs(u - cu)) * 2;
        }
    }

    /** Height over the eaves of the street gable's top at u (the coping sits on it), by its kind. */
    static double gableAt(Design dz, Frame f, double u) {
        double cu = f.w / 2.0, off = Math.abs(u - cu), apex = cu * 2, r = (cu - off) * 2;
        switch (dz.roof) {
            case STEPPED: return 2 * Math.ceil((r + 1) / 2);                       // steps two high
            case SPOUT: return off < 1.5 ? apex + 2 : r;                           // a straight spout up the middle
            case NECK: return off < 1.5 ? apex + 1 : Math.min(r + 1, 3);           // a neck over low shoulders
            case BELL: return off < 1.5 ? apex + 1 : Math.max(2, apex + 1 - (off - 1.5) * (off - 1.5) * 1.4);
            default: return r + 1;
        }
    }

    /**
     * Builds the house on its cells (the floor block at {@code floor - 1}); the door at (doorX, doorZ) facing the street on side
     * {@code facing} (0 N .. 3 W, the side the house looks to). Returns the height above the floor.
     */
    static int build(CityPlan plan, Frame f, Set<Long> cells, int floor, int facing, int doorX, int doorZ, Design dz) {
        String[] pal = PALETTES[Math.floorMod(dz.palette, PALETTES.length)];
        String wall = pal[1], blob = pal[2], trim = pal[3], trimSlab = pal[4], roof = pal[5], roofSlab = pal[6], key = pal[7];
        boolean modern = dz.roof == FLAT;
        int eaves = eaves(dz.floors);
        String door = "minecraft:" + WOODS[dz.wood] + "_door[facing=" + DIRS[(facing + 2) % 4] + ",half=%s,hinge=left,open=false]";
        double cu = f.w / 2.0;
        int top = 0;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double u = f.u(x, z), v = f.v(x, z);
            boolean edge = false;
            for (int[] s : STEP) if (!cells.contains(CityPlan.cell(x + s[0], z + s[1]))) edge = true;
            // which face: the nearest edge of the rectangle (front 0, right 1, back 2, left 3); a corner where two are within a block
            double[] dist = {v, f.w - u, f.d - v, u};
            int face = 0;
            for (int k = 1; k < 4; k++) if (dist[k] < dist[face]) face = k;
            int near = 0;
            for (double dd : dist) if (dd < 1.0) near++;
            boolean corner = near >= 2;
            boolean isDoor = x == doorX && z == doorZ;
            double along = face == 0 || face == 2 ? u : v, span = face == 0 || face == 2 ? f.w : f.d;
            boolean windowed = face == 0 || face == 2 || dz.roof == HIPPED || modern;   // side walls are party walls but for villas
            boolean loadCol = dz.ground == LOADING && face == 0 && Math.abs(u - cu) < 1.2;
            plan.set(x, floor - 1, z, edge ? "minecraft:polished_deepslate" : "minecraft:spruce_planks");
            for (int y = 0; y <= eaves; y++) {
                String id;
                boolean course = y == eaves || (y >= 4 && (y - 4) % 4 == 0);   // string course at each floor, cornice at the eaves
                int storey = y < 5 ? 0 : (y - 5) / 4 + 1, yy = y < 5 ? y : (y - 5) % 4;   // row within the storey (0 the sill row)
                boolean bayHit = along >= 1 && along <= span - 1 && Math.floorMod((int) Math.floor(along), dz.bay) == 1;
                boolean win;
                if (!edge || corner || !windowed || isDoor) win = false;
                else if (storey == 0) win = face == 0 && dz.ground == SHOP ? y >= 1 && y <= 3 && Math.floorMod((int) Math.floor(u), 4) != 0 : (y == 1 || y == 2) && (modern ? along >= 1 && along <= span - 1 : bayHit);
                else win = (yy == 1 || yy == 2) && (modern ? along >= 1 && along <= span - 1 : bayHit);
                if (!edge) id = course ? "minecraft:spruce_planks" : CityPlan.AIR;
                else if (isDoor && y <= 1) id = String.format(door, y == 0 ? "lower" : "upper");
                else if (isDoor && y == 2) id = "minecraft:glass";
                else if (loadCol && !course && y >= 1) id = y == 3 || (storey > 0 && yy == 3) ? trim : "minecraft:dark_oak_planks";   // loading doors up the middle
                else if (course) id = storey == 0 && y == 4 && dz.ground == SHOP && face == 0 && !corner ? "minecraft:dark_oak_planks"   // a shop's sign band
                        : !modern && dz.lintel == 1 && y > 4 && bayHit && windowed && !corner ? key : trim;   // the band, a keystone over each window
                else if (y == 0) id = "minecraft:polished_deepslate";             // plinth
                else if (win) id = "minecraft:glass";
                else if (!modern && dz.lintel == 0 && dz.bay == 3 && storey > 0 && bayHit && windowed && !corner && yy == 0) id = trim;   // a sill under spaced windows (under close ones it made a chequer)
                else id = clump(x, y, z) ? blob : wall;
                plan.set(x, floor + y, z, id);
            }
            // the shop's awning over the pavement in front (never over a carriageway): top-half trapdoors under striped carpet,
            // as the CITY-7 shopfronts (a closed top trapdoor is a flat plate whatever its facing)
            if (edge && face == 0 && dz.ground == SHOP && !corner) {
                int ax = x + STEP[facing][0], az = z + STEP[facing][1];
                Integer k = plan.streetKind.get(CityPlan.cell(ax, az));
                if (!cells.contains(CityPlan.cell(ax, az)) && (k == null || k == 1)) {
                    String[][] stripes = {{"white", "red"}, {"white", "green"}, {"white", "blue"}, {"yellow", "brown"}, {"white", "orange"}};
                    String[] col = stripes[Math.floorMod(dz.palette + dz.wood, stripes.length)];
                    plan.set(ax, floor + 3, az, "minecraft:" + WOODS[dz.wood] + "_trapdoor[facing=" + DIRS[facing] + ",half=top,open=false]");
                    plan.set(ax, floor + 4, az, "minecraft:" + col[Math.floorMod((int) Math.floor(u), 2)] + "_carpet");
                }
            }
            if (isDoor && dz.ground == PORCH) {
                int ax = x + STEP[facing][0], az = z + STEP[facing][1];
                Integer k = plan.streetKind.get(CityPlan.cell(ax, az));
                if (k != null && k == 1) plan.set(ax, floor + 2, az, "minecraft:" + WOODS[dz.wood] + "_slab[type=top]");
            }
            int y0 = floor + eaves;
            double r = roofAt(dz, f, u, v);
            int rt = (int) Math.floor(r);
            boolean half = r - rt >= 0.5;
            boolean gableWall = edge && (dz.toStreet() ? face == 0 || face == 2 : dz.roof == CORNICE && (face == 1 || face == 3));
            if (modern) {                                             // flat roof behind a parapet
                plan.set(x, y0 + 1, z, edge ? trim : "minecraft:smooth_stone_slab[type=bottom]");
                top = Math.max(top, eaves + 1);
            } else if (gableWall) {
                // the gable wall: the street gable by its kind (the back one plain), a side gable of a cornice house plain;
                // a slab coping on top of every step, a window in the street gable
                double g = dz.toStreet() && face == 0 ? gableAt(dz, f, u) : r + 1;
                int gt = (int) Math.floor(g);
                for (int y = y0 + 1; y <= y0 + gt; y++) plan.set(x, y, z, face == 0 && Math.abs(u - cu) < 1 && y == y0 + 2 ? "minecraft:glass" : clump(x, y, z) ? blob : wall);
                plan.set(x, y0 + gt + 1, z, trimSlab);
                if (face == 0 && dz.roof == NECK && Math.abs(Math.abs(u - cu) - 2) < 0.5) plan.set(x, y0 + gt + 1, z, key);   // claws at the neck's shoulders
                top = Math.max(top, eaves + gt + 1);
                if (gt < rt) for (int y = y0 + gt + 2; y <= y0 + rt; y++) plan.set(x, y, z, y > y0 + rt - 3 ? roof : CityPlan.AIR);   // the roof behind a low shoulder
            } else {
                // the roof's skin three blocks thick (a 2:1 pitch steps two between neighbours on a slant), the attic hollow under it
                for (int y = y0 + 1; y <= y0 + rt; y++) plan.set(x, y, z, y > y0 + rt - 3 ? roof : CityPlan.AIR);
                if (half) plan.set(x, y0 + rt + 1, z, roofSlab);
                else if (rt == 0) plan.set(x, y0 + 1, z, roofSlab);
                top = Math.max(top, eaves + rt + 1);
            }
            // a dormer in a cornice roof over the middle of the front
            if (dz.roof == CORNICE && Math.abs(u - cu) < 1.6 && v < 3.5 && !gableWall) {
                for (int y = y0 + 1; y <= y0 + 3; y++) plan.set(x, y, z, v < 1.2 ? (y == y0 + 2 && Math.abs(u - cu) < 0.8 ? "minecraft:glass" : trim) : roof);
                plan.set(x, y0 + 4, z, roofSlab);
                top = Math.max(top, eaves + 4);
            }
        }
        // a hoist beam out from the top of the street gable (merchant houses, warehouses), a chimney at the back
        long best = Long.MIN_VALUE, chim = Long.MIN_VALUE;
        double bd = 9, cd = 99;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double u = f.u(x, z), v = f.v(x, z);
            if (v < 1 && Math.abs(u - cu) < bd) { bd = Math.abs(u - cu); best = c; }
            double dc = Math.abs(u - (cu - 1.5)) + Math.abs(v - (f.d - 2.5));
            if (dc < cd) { cd = dc; chim = c; }
        }
        if (best != Long.MIN_VALUE && (dz.toStreet() || dz.ground == LOADING) && !modern) {
            int x = CityPlan.cellX(best), z = CityPlan.cellZ(best);
            double g = dz.toStreet() ? gableAt(dz, f, f.u(x, z)) : 0;
            int y = floor + eaves + (int) Math.floor(g) - 1, bx = x + STEP[facing][0], bz = z + STEP[facing][1];
            if (!cells.contains(CityPlan.cell(bx, bz)) && y - floor > 6) { plan.set(bx, y, bz, "minecraft:dark_oak_fence"); plan.set(bx, y - 1, bz, "minecraft:chain[axis=y]"); }
        }
        if (chim != Long.MIN_VALUE && !modern) {
            int x = CityPlan.cellX(chim), z = CityPlan.cellZ(chim);
            int rt = (int) Math.floor(roofAt(dz, f, f.u(x, z), f.v(x, z)));
            for (int y = floor + eaves + 1; y <= floor + eaves + rt + 2; y++) plan.set(x, y, z, "minecraft:bricks");
            top = Math.max(top, eaves + rt + 2);
        }
        return top;
    }

    /**
     * A tower mill (stellingmolen) on its cells around their middle (cx0, cz0): an octagonal brick body narrowing upward, a stage
     * with a railing at 6, a timber cap; four sails in the upright plane square to (sx, sz), the lowest tip 8 over the floor
 * (well over the 5 kept clear above a street).
     * Returns the height above the floor.
     */
    static int windmill(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, int sx, int sz) {
        int body = 14;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = Math.abs(x + 0.5 - cx0), dz = Math.abs(z + 0.5 - cz0), oct = Math.max(Math.max(dx, dz), (dx + dz) / 1.3);
            plan.set(x, floor - 1, z, oct <= 4.6 ? "minecraft:spruce_planks" : "minecraft:cobblestone");
            for (int y = 0; y <= body + 3; y++) {
                double rad = 4.6 - y * 0.12;                                   // the body narrows upward
                String id = CityPlan.AIR;
                if (y <= body && oct <= rad && oct > rad - 1.2) id = x == doorX && z == doorZ && y <= 1 ? "minecraft:dark_oak_door[facing=" + DIRS[(facing + 2) % 4] + ",half=" + (y == 0 ? "lower" : "upper") + ",hinge=left,open=false]"
                        : y % 5 == 3 && (x + z) % 3 == 0 ? "minecraft:glass" : y < 2 ? "minecraft:stone_bricks" : clump(x, y, z) ? "minecraft:granite" : "minecraft:bricks";
                else if (y == 6 && oct > rad && oct <= 5.6) id = "minecraft:spruce_slab[type=top]";   // the stage
                else if (y == 7 && oct > 5.0 && oct <= 5.6) id = "minecraft:spruce_fence";
                else if (y > body && oct <= 2.8 - (y - body - 1) * 0.9) id = "minecraft:dark_oak_planks";   // the cap
                plan.set(x, floor + y, z, id);
            }
        }
        sails(plan, cx0, cz0, floor + body + 2, sx, sz);
        return body + 11;
    }

    /**
     * CITY-12 (user 11-03 "继续多样化升级"): mill and water tower designs. Mills: the brick tower mill (stellingmolen) with its stage,
     * the timber smock mill (achtkant) on a brick foot, the post mill (standerdmolen) - its body on a post over a closed round
     * foot - all with the hub at 16 over the floor and 5 out, so their sails sweep the same columns. Water towers: the round
     * brick one under a copper cone, a square one with a hipped roof over its tank, a 1930s concrete mushroom.
     */
    static final String[] MILLS = {"stelling", "achtkant", "standerd"}, WATERS = {"baksteen", "vierkant", "beton"};
    static final int STELLING = 0, ACHTKANT = 1, STANDERD = 2, BAKSTEEN = 0, WSQUARE = 1, BETON = 2;

    static double millBody(int design) {
        return design == STANDERD ? 3.6 : 4.6;
    }

    static double waterBody(int design) {
        return design == WSQUARE ? 2.9 : 3.1;
    }

    static int mill(int design, CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, int sx, int sz) {
        switch (design) {
            case ACHTKANT: return achtkant(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, sx, sz);
            case STANDERD: return standerd(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, sx, sz);
            default: return windmill(plan, cells, cx0, cz0, floor, facing, doorX, doorZ, sx, sz);
        }
    }

    static int water(int design, CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        switch (design) {
            case WSQUARE: return waterSquare(plan, cells, cx0, cz0, floor, facing, doorX, doorZ);
            case BETON: return waterConcrete(plan, cells, cx0, cz0, floor, facing, doorX, doorZ);
            default: return waterTower(plan, cells, cx0, cz0, floor, facing, doorX, doorZ);
        }
    }

    private static String doorAt(int facing, int y) {
        return "minecraft:dark_oak_door[facing=" + DIRS[(facing + 2) % 4] + ",half=" + (y == 0 ? "lower" : "upper") + ",hinge=left,open=false]";
    }

    /** The smock mill: an octagonal brick foot 3 high, a tarred timber body narrowing to the cap, white-framed windows, a timber cap. */
    static int achtkant(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, int sx, int sz) {
        int body = 14;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = Math.abs(x + 0.5 - cx0), dz = Math.abs(z + 0.5 - cz0), oct = Math.max(Math.max(dx, dz), (dx + dz) / 1.3);
            plan.set(x, floor - 1, z, oct <= 4.6 ? "minecraft:spruce_planks" : "minecraft:cobblestone");
            for (int y = 0; y <= body + 3; y++) {
                double rad = 4.6 - y * 0.15;
                String id = CityPlan.AIR;
                if (y <= body && oct <= rad && oct > rad - 1.2) id = x == doorX && z == doorZ && y <= 1 ? doorAt(facing, y)
                        : y < 3 ? "minecraft:bricks" : y % 5 == 0 && (x + z) % 3 == 0 ? "minecraft:birch_planks" : y % 5 == 1 && (x + z) % 3 == 0 ? "minecraft:glass" : "minecraft:dark_oak_planks";
                else if (y > body && oct <= 2.6 - (y - body - 1) * 0.9) id = "minecraft:spruce_planks";   // the cap
                plan.set(x, floor + y, z, id);
            }
        }
        sails(plan, cx0, cz0, floor + body + 2, sx, sz);
        return body + 11;
    }

    /** The post mill: a closed round brick foot under a cone (its door), the post through it, the timber body 7 by 5 on top turning to the wind, its sails at 16. */
    static int standerd(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ, int sx, int sz) {
        int px = -sz, pz = sx;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, r = Math.hypot(dx, dz), a = dx * sx + dz * sz, w = dx * px + dz * pz;
            plan.set(x, floor - 1, z, r <= 3.6 ? "minecraft:bricks" : "minecraft:gravel");
            for (int y = 0; y <= 18; y++) {
                String id = CityPlan.AIR;
                if (y <= 3 && r <= 3.6 && r > 2.5) id = x == doorX && z == doorZ && y <= 1 ? doorAt(facing, y) : y == 3 ? "minecraft:stone_bricks" : "minecraft:bricks";   // the round foot
                else if (y >= 4 && y <= 6 && r <= 3.6 - (y - 4) * 1.1 && r > 2.5 - (y - 4) * 1.1) id = "minecraft:deepslate_tiles";   // its cone
                else if (y <= 8 && r < 0.8) id = "minecraft:stripped_oak_log[axis=y]";   // the post
                else if (y >= 8 && y <= 15 && Math.abs(a) <= 3.4 && Math.abs(w) <= 2.4) {   // the body
                    boolean wall = Math.abs(a) > 2.4 || Math.abs(w) > 1.4;
                    id = y == 8 ? "minecraft:spruce_planks" : wall ? (y == 11 && Math.abs(w) < 0.9 ? "minecraft:glass" : "minecraft:spruce_planks") : CityPlan.AIR;
                } else if (y == 16 && Math.abs(a) <= 3.4 && Math.abs(w) <= 2.4) id = Math.abs(w) > 1.4 ? "minecraft:spruce_slab[type=bottom]" : "minecraft:spruce_planks";   // its curved roof
                else if (y == 17 && Math.abs(a) <= 3.4 && Math.abs(w) <= 1.4) id = Math.abs(w) > 0.4 ? "minecraft:spruce_slab[type=bottom]" : CityPlan.AIR;
                plan.set(x, floor + y, z, id);
            }
        }
        // the axle out of the body's front to the hub, the tail pole down its back
        int tx = (int) Math.floor(cx0), tz = (int) Math.floor(cz0);
        plan.set(tx + sx * 4, floor + 16, tz + sz * 4, "minecraft:dark_oak_log[axis=" + (sx != 0 ? "x" : "z") + "]");
        for (int k = 4; k <= 6; k++) for (int dy = 0; dy <= 2; dy++) plan.set(tx - sx * k, floor + 15 - (k - 4) * 3 - dy, tz - sz * k, "minecraft:spruce_fence");
        sails(plan, cx0, cz0, floor + 16, sx, sz);
        return 25;
    }

    /** The square water tower: a brick shaft 17 with pilasters, the tank house wider over it, a hipped tile roof, a finial. */
    static int waterSquare(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        int shaft = 17, tank = 5;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, ch = Math.max(Math.abs(dx), Math.abs(dz));
            boolean corner = Math.abs(Math.abs(dx) - Math.abs(dz)) < 1.0, axis = Math.abs(dx) < 0.9 || Math.abs(dz) < 0.9;
            if (ch > 3.4) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= shaft + tank + 5; y++) {
                String id = CityPlan.AIR;
                if (y < shaft && ch <= 2.9 && ch > 1.9) id = x == doorX && z == doorZ && y <= 1 ? doorAt(facing, y) : corner ? "minecraft:stone_bricks" : y % 6 == 3 && axis ? "minecraft:glass" : "minecraft:bricks";
                else if (y >= shaft && y < shaft + tank && ch > 2.4) id = y == shaft || y == shaft + tank - 1 ? "minecraft:stone_bricks" : y == shaft + 2 && !corner ? "minecraft:glass" : "minecraft:bricks";
                else if (y == shaft && ch <= 2.4) id = "minecraft:stone_bricks";
                else if (y >= shaft + tank && ch <= 3.4 - (y - shaft - tank) * 0.9 && ch > 2.3 - (y - shaft - tank) * 0.9) id = "minecraft:deepslate_tiles";   // the hipped roof
                plan.set(x, floor + y, z, id);
            }
        }
        plan.set((int) Math.floor(cx0), floor + shaft + tank + 4, (int) Math.floor(cz0), "minecraft:lightning_rod[facing=up]");
        return shaft + tank + 5;
    }

    /** The 1930s concrete water tower: a round plinth with the door, a slim shaft, the wide drum of the tank with a band of windows, a flat roof with a railing. */
    static int waterConcrete(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        int shaft = 18, tank = 5;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double dx = x + 0.5 - cx0, dz = z + 0.5 - cz0, r = Math.hypot(dx, dz);
            boolean axis = Math.abs(dx) < 0.9 || Math.abs(dz) < 0.9;
            if (r > 4.6) continue;
            plan.set(x, floor - 1, z, r <= 3.1 ? "minecraft:smooth_stone" : "minecraft:gravel");
            for (int y = 0; y <= shaft + tank + 1; y++) {
                String id = CityPlan.AIR;
                if (y <= 3 && r <= 3.1 && r > 2.0) id = x == doorX && z == doorZ && y <= 1 ? doorAt(facing, y) : y == 3 ? "minecraft:smooth_stone" : "minecraft:light_gray_concrete";   // the plinth
                else if (y == 3 && r <= 2.0) id = "minecraft:smooth_stone";
                else if (y > 3 && y < shaft && r <= 2.0 && r > 1.0) id = axis && y % 4 == 2 ? "minecraft:glass" : "minecraft:light_gray_concrete";
                else if (y >= shaft && y < shaft + tank && r <= 4.6 && r > 3.5) id = y == shaft + 2 ? "minecraft:glass" : "minecraft:white_concrete";
                else if (y == shaft && r <= 3.5) id = "minecraft:white_concrete";
                else if (y == shaft + tank && r <= 4.6) id = "minecraft:smooth_stone_slab[type=bottom]";
                else if (y == shaft + tank + 1 && r > 4.1 && r <= 4.6) id = "minecraft:iron_bars";
                plan.set(x, floor + y, z, id);
            }
        }
        return shaft + tank + 2;
    }

    /** A mill's sails: a cross of lattice arms (fences) in the plane square to (sx, sz) from a hub 5 out at {@code hy}, each with its cloth (white wool) along one side, turning the same way round. */
    static void sails(CityPlan plan, double cx0, double cz0, int hy, int sx, int sz) {
        int hx = (int) Math.floor(cx0) + sx * 5, hz = (int) Math.floor(cz0) + sz * 5, px = -sz, pz = sx;   // the hub clear of the body (radius 3.6 where the lowest sail passes)
        plan.set(hx, hy, hz, "minecraft:dark_oak_log[axis=" + (sx != 0 ? "x" : "z") + "]");
        for (int k = 1; k <= 8; k++) {
            plan.set(hx + px * k, hy, hz + pz * k, "minecraft:spruce_fence");
            plan.set(hx - px * k, hy, hz - pz * k, "minecraft:spruce_fence");
            plan.set(hx, hy + k, hz, "minecraft:spruce_fence");
            plan.set(hx, hy - k, hz, "minecraft:spruce_fence");
            if (k < 2) continue;
            plan.set(hx + px * k, hy + 1, hz + pz * k, "minecraft:white_wool");
            plan.set(hx - px * k, hy - 1, hz - pz * k, "minecraft:white_wool");
            plan.set(hx - px, hy + k, hz - pz, "minecraft:white_wool");
            plan.set(hx + px, hy - k, hz + pz, "minecraft:white_wool");
        }
    }

    /** The columns a windmill's sails reach over (they must not hang over water). */
    static Set<Long> sailCells(double cx0, double cz0, int sx, int sz) {
        Set<Long> out = new HashSet<>();
        int hx = (int) Math.floor(cx0) + sx * 5, hz = (int) Math.floor(cz0) + sz * 5, px = -sz, pz = sx;
        for (int k = -9; k <= 9; k++) out.add(CityPlan.cell(hx + px * k, hz + pz * k));
        return out;
    }

    /**
     * A water tower (watertoren): a round brick shaft with trim bands and slit windows, the wider tank on top under a green copper
     * cone. Returns the height above the floor.
     */
    static int waterTower(CityPlan plan, Set<Long> cells, double cx0, double cz0, int floor, int facing, int doorX, int doorZ) {
        int shaft = 16, tank = 5;
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            double r = Math.hypot(x + 0.5 - cx0, z + 0.5 - cz0);
            if (r > 4.6) continue;
            plan.set(x, floor - 1, z, "minecraft:stone_bricks");
            for (int y = 0; y <= shaft + tank + 5; y++) {
                String id = CityPlan.AIR;
                if (y < shaft && r <= 3.1 && r > 2.0) id = x == doorX && z == doorZ && y <= 1 ? "minecraft:dark_oak_door[facing=" + DIRS[(facing + 2) % 4] + ",half=" + (y == 0 ? "lower" : "upper") + ",hinge=left,open=false]"
                        : y % 4 == 0 ? "minecraft:smooth_sandstone" : y % 4 == 2 && Math.floorMod(x * 7 + z * 3, 5) == 0 ? "minecraft:glass" : "minecraft:bricks";
                else if (y >= shaft && y < shaft + tank && r <= 4.6 && r > 3.5) id = y == shaft || y == shaft + tank - 1 ? "minecraft:smooth_sandstone" : y == shaft + 2 && Math.floorMod(x + z, 3) == 0 ? "minecraft:glass" : "minecraft:bricks";
                else if (y >= shaft && y < shaft + tank && r <= 3.5) id = y == shaft ? "minecraft:stone_bricks" : CityPlan.AIR;
                else if (y >= shaft + tank && r <= 4.6 - (y - shaft - tank) * 0.95) id = r > 3.6 - (y - shaft - tank) * 0.95 || y == shaft + tank + 4 ? "minecraft:waxed_oxidized_cut_copper" : CityPlan.AIR;
                else if (y >= shaft && y < shaft + 1 && r <= 4.6) id = "minecraft:stone_bricks";
                plan.set(x, floor + y, z, id);
            }
        }
        return shaft + tank + 5;
    }

    /** Brick laid in clumps of the second colour (CITY-7: by clumps, not block by block). */
    static boolean clump(int x, int y, int z) {
        long h = (x / 3) * 0x9E3779B97F4A7C15L ^ (y / 2) * 0xC2B2AE3D27D4EB4FL ^ (z / 3) * 0x165667B19E3779F9L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xff) < 36;
    }
}
