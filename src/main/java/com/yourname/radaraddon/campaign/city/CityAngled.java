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
 * Only the door carries a facing: the compass side nearest the street, as every lot's door (CITY-6 gate).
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
            double[] xs = {ox, ox + ux * w, ox + vx * d, ox + ux * w + vx * d}, zs = {oz, oz + uz * w, oz + vz * d, oz + uz * w + vz * d};
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            for (int k = 0; k < 4; k++) {
                x0 = Math.min(x0, (int) Math.floor(xs[k]) - 1); x1 = Math.max(x1, (int) Math.ceil(xs[k]) + 1);
                z0 = Math.min(z0, (int) Math.floor(zs[k]) - 1); z1 = Math.max(z1, (int) Math.ceil(zs[k]) + 1);
            }
            Set<Long> out = new HashSet<>();
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (in(x, z)) out.add(CityPlan.cell(x, z));
            return out;
        }
    }

    /** {name, wall, wall blobs, trim, trim slab, roof, roof slab}: the CITY-7 palette (bricks with granite in clumps, yellow brick, plaster). */
    static final String[][] STYLES = {
            {"brick", "minecraft:bricks", "minecraft:granite", "minecraft:smooth_sandstone", "minecraft:smooth_sandstone_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]"},
            {"brick-red-roof", "minecraft:bricks", "minecraft:granite", "minecraft:calcite", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:red_nether_bricks", "minecraft:red_nether_brick_slab[type=bottom]"},
            {"yellow", "minecraft:end_stone_bricks", "minecraft:smooth_sandstone", "minecraft:smooth_sandstone", "minecraft:smooth_sandstone_slab[type=bottom]", "minecraft:deepslate_tiles", "minecraft:deepslate_tile_slab[type=bottom]"},
            {"plaster", "minecraft:white_concrete", "minecraft:calcite", "minecraft:smooth_quartz", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:polished_blackstone_bricks", "minecraft:polished_blackstone_brick_slab[type=bottom]"},
            {"brick-white-trim", "minecraft:bricks", "minecraft:granite", "minecraft:smooth_quartz", "minecraft:smooth_quartz_slab[type=bottom]", "minecraft:polished_blackstone_bricks", "minecraft:polished_blackstone_brick_slab[type=bottom]"},
    };

    static final String[] DIRS = {"north", "east", "south", "west"};
    static final int[][] STEP = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /** Eaves (cornice) height above the floor for this many storeys: 5 for the ground floor, 4 for each above (CITY-7). */
    static int eaves(int floors) {
        return 5 + 4 * (floors - 1) - 1;
    }

    /**
     * Builds the house on its cells (the floor block at {@code floor - 1}); the door at (doorX, doorZ) facing the street on side
     * {@code facing} (0 N .. 3 W, the side the house looks to). gable: the ridge runs back from the street, a stepped gable to it;
     * else the ridge runs along the street behind a cornice. shop: a ground floor of shop windows. Returns the height above the floor.
     */
    static int build(CityPlan plan, Frame f, Set<Long> cells, int floor, int facing, int doorX, int doorZ, int floors, int style, boolean gable, boolean shop) {
        String[] st = STYLES[Math.floorMod(style, STYLES.length)];
        String wall = st[1], blob = st[2], trim = st[3], trimSlab = st[4], roof = st[5], roofSlab = st[6];
        int eaves = eaves(floors);
        String door = "minecraft:spruce_door[facing=" + DIRS[(facing + 2) % 4] + ",half=%s,hinge=left,open=false]";
        double apexU = f.w / 2.0, apexV = f.d / 2.0;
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
            boolean gableFace = gable ? face == 0 || face == 2 : face == 1 || face == 3;
            // roof height over the eaves: 2 up for each block in from the eaves (2:1) across a narrow gabled house, 1 (45 degrees)
            // along a deep one under a cornice
            double r = gable ? (apexU - Math.abs(u - apexU)) * 2 : (apexV - Math.abs(v - apexV));
            boolean isDoor = x == doorX && z == doorZ;
            plan.set(x, floor - 1, z, edge ? "minecraft:polished_deepslate" : "minecraft:spruce_planks");
            for (int y = 0; y <= eaves; y++) {
                String id;
                boolean course = y == eaves || (y >= 4 && (y - 4) % 4 == 0);           // string course at each floor, cornice at the eaves
                if (!edge) id = course ? "minecraft:spruce_planks" : CityPlan.AIR;
                else if (isDoor && y <= 1) id = String.format(door, y == 0 ? "lower" : "upper");
                else if (isDoor && y == 2) id = "minecraft:glass";
                else if (course) id = trim;
                else if (y == 0) id = "minecraft:polished_deepslate";             // plinth
                else id = window(face, corner, u, v, f, y, shop, isDoor) ? "minecraft:glass" : sill(face, corner, u, v, f, y, shop) ? trim : clump(x, y, z) ? blob : wall;
                plan.set(x, floor + y, z, id);
            }
            int rt = (int) Math.floor(r), y0 = floor + eaves;
            boolean half = r - rt >= 0.5;
            if (edge && gableFace) {
                // the gable wall up to the roof line and a block over it, a slab coping on each step; a window in its middle
                for (int y = y0 + 1; y <= y0 + rt + 1; y++) plan.set(x, y, z, Math.abs(u - apexU) < 1 && face == 0 && y == y0 + 2 ? "minecraft:glass" : clump(x, y, z) ? blob : wall);
                plan.set(x, y0 + rt + 2, z, trimSlab);
                top = Math.max(top, eaves + rt + 2);
            } else {
                // the roof's skin three blocks thick (a 2:1 pitch steps two between neighbours on a slant), the attic hollow under it
                for (int y = y0 + 1; y <= y0 + rt; y++) plan.set(x, y, z, y > y0 + rt - 3 ? roof : CityPlan.AIR);
                if (half) plan.set(x, y0 + rt + 1, z, roofSlab);
                top = Math.max(top, eaves + rt + 1);
            }
        }
        // a hoist beam out from the top of the street gable, a chimney at the back
        if (gable) {
            long best = Long.MIN_VALUE, chim = Long.MIN_VALUE;
            double bd = 9, cd = 99;
            for (long c : cells) {
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                double u = f.u(x, z), v = f.v(x, z);
                if (v < 1 && Math.abs(u - apexU) < bd) { bd = Math.abs(u - apexU); best = c; }
                double dc = Math.abs(u - (apexU - 1.5)) + Math.abs(v - (f.d - 2.5));
                if (dc < cd) { cd = dc; chim = c; }
            }
            if (best != Long.MIN_VALUE) {
                int x = CityPlan.cellX(best), z = CityPlan.cellZ(best);
                double r = (apexU - Math.abs(f.u(x, z) - apexU)) * 2;
                int y = floor + eaves + (int) Math.floor(r) - 1, bx = x + STEP[facing][0], bz = z + STEP[facing][1];
                if (!cells.contains(CityPlan.cell(bx, bz)) && y - floor > 6) plan.set(bx, y, bz, "minecraft:dark_oak_fence");
            }
            if (chim != Long.MIN_VALUE) {
                int x = CityPlan.cellX(chim), z = CityPlan.cellZ(chim);
                double r = (apexU - Math.abs(f.u(x, z) - apexU)) * 2;
                for (int y = floor + eaves + 1; y <= floor + eaves + (int) Math.floor(r) + 2; y++) plan.set(x, y, z, "minecraft:bricks");
                top = Math.max(top, eaves + (int) Math.floor(r) + 2);
            }
        }
        return top;
    }

    /** A window cell: front and back faces only (side walls are party walls), two blocks tall in each storey, every third block. */
    private static boolean window(int face, boolean corner, double u, double v, Frame f, int y, boolean shop, boolean isDoor) {
        if (corner || (face != 0 && face != 2) || isDoor) return false;
        double along = face == 0 || face == 2 ? u : v;
        if (along < 1 || along > f.w - 1) return false;
        if (y >= 1 && y <= 3) return face == 0 && shop ? y <= 3 : y <= 2 && Math.floorMod((int) Math.floor(along), 3) == 1;   // ground floor
        int yy = (y - 5) % 4;
        return y >= 5 && (yy == 1 || yy == 2) && Math.floorMod((int) Math.floor(along), 3) == 1;
    }

    /** The trim block under and over each upper window (sill and lintel). */
    private static boolean sill(int face, boolean corner, double u, double v, Frame f, int y, boolean shop) {
        if (corner || (face != 0 && face != 2) || y < 5) return false;
        double along = u;
        if (along < 1 || along > f.w - 1 || Math.floorMod((int) Math.floor(along), 3) != 1) return false;
        int yy = (y - 5) % 4;
        return yy == 0 || yy == 3;
    }

    /** Brick laid in clumps of the second colour (CITY-7: by clumps, not block by block). */
    private static boolean clump(int x, int y, int z) {
        long h = (x / 3) * 0x9E3779B97F4A7C15L ^ (y / 2) * 0xC2B2AE3D27D4EB4FL ^ (z / 3) * 0x165667B19E3779F9L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xff) < 36;
    }
}
