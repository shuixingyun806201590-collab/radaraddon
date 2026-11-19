package com.yourname.radaraddon.campaign.city;

import java.util.List;
import java.util.Random;

/**
 * Houses on the lots, built in a lot's local frame: u along the street (0..w-1), v from the front (0, door side) to the back, y up
 * from the floor (feet level). CITY-6 (user 11-03 "按样稿移植，主要是把美术资源挪过来"): every lot is a building of the Rotterdam
 * sample board (CityTemplates: the Python prototype's own houses exported block for block - gabled row houses and shops with
 * their rooms and back yards, merchant houses, Jugendstil, Nieuwe Bouwen blocks, Kiefhoek rows, cottages, apartment blocks,
 * warehouses, the hotel and the public buildings by the square). The type string names the template ("rt:<index>:<name>").
 */
final class CityHouses {
    private CityHouses() {}

    private static final String PREFIX = "rt:";
    private static final String[] NAMES = {"north", "east", "south", "west"};

    static CityTemplates.Template template(String type) {
        int a = PREFIX.length(), b = type.indexOf(':', a);
        return CityTemplates.get(Integer.parseInt(type.substring(a, b)));
    }

    static String type(CityTemplates.Template t) {
        return PREFIX + t.index + ":" + t.name;
    }

    /** Types built wall to wall in a terrace (CITY-4 density): the prototype's party-wall houses. */
    static boolean terrace(String type) {
        return template(type).terrace;
    }

    /**
     * A building for a lot, by the street's character as the prototype picks them: the main street (shops, merchant houses,
     * Jugendstil, apartment and modern blocks), side streets near the centre (row houses, cottages), outer side streets (cottages,
     * Kiefhoek rows), harbour fronts (warehouses), and now and then a public building by the square.
     */
    static String pick(Random r, boolean main, boolean nearCentre, boolean byPlaza, boolean harbour) {
        double x = r.nextDouble();
        String kind;
        if (byPlaza && x < 0.18) kind = "plaza";
        else if (harbour && x < 0.75) kind = "harbour";
        else if (main) kind = x < 0.85 ? "main" : "cliff";
        else if (nearCentre) kind = x < 0.7 ? "upper" : "main";
        else kind = x < 0.6 ? "branch" : "upper";
        List<CityTemplates.Template> ts = CityTemplates.kind(kind);
        if (ts.isEmpty()) ts = CityTemplates.kind("main");
        return type(ts.get(r.nextInt(ts.size())));
    }

    /** CITY-7: a template of one kind (landmarks the planner places on purpose: church, park, tram, industry). */
    static String ofKind(Random r, String kind) {
        List<CityTemplates.Template> ts = CityTemplates.kind(kind);
        return ts.isEmpty() ? null : type(ts.get(r.nextInt(ts.size())));
    }

    static String kindOf(String type) {
        return template(type).kind;
    }

    static int width(String type) {
        return template(type).w;
    }

    static int depth(String type) {
        return template(type).d;
    }

    /** {door x, door z, outside x, outside z, door y above the floor}: the template's street door; the pavement cell in front of the lot. */
    /** CITY-7: the building's own depth; the lot may be cut back to it (the back yard shortened) to fit between streets. */
    static int core(String type) {
        return template(type).core;
    }

    static int[] door(String type, int[] rect, int facing, boolean back) {
        CityTemplates.Template t = template(type);
        Local l = new Local(rect, facing, 0);
        int u = t.doorX, v = back ? l.d - 1 : t.doorZ, o = back ? l.d : -1;
        return new int[]{l.x(u, v), l.z(u, v), l.x(u, o), l.z(u, o), back ? 0 : t.doorY};
    }

    /**
     * CITY-10 (user 11-03 "还需要", after "需要更多多样化"): a template's materials swapped by family, its shape kept - red brick to the
     * house's wall brick (red, dark clinker, yellow), deepslate tiles to its roof (deepslate, blackstone, red nether brick, clay
     * brick), sandstone trim to quartz - each family by its full block, stairs, slab and wall (properties kept).
     */
    static String recolour(String state, String wall, String roof, boolean quartz) {
        int b = state.indexOf('[');
        String id = b < 0 ? state : state.substring(0, b), props = b < 0 ? "" : state.substring(b);
        if (!id.startsWith("minecraft:")) return state;
        String n = id.substring(10), m = swap(n, "brick", wall);
        if (m == null) m = swap(n, "deepslate_tile", roof);
        if (m == null && n.equals("granite") && !wall.equals("brick")) m = wall.equals("red_nether_brick") ? "nether_bricks" : wall.equals("stone_brick") ? "cracked_stone_bricks" : "end_stone_bricks";   // the clumps follow the brick (CITY-30: a hill town's stone)
        if (m == null && quartz) m = QUARTZ.get(n);
        return m == null ? state : "minecraft:" + m + props;
    }

    private static final java.util.Map<String, String> QUARTZ = java.util.Map.of(
            "smooth_sandstone", "smooth_quartz", "smooth_sandstone_stairs", "smooth_quartz_stairs", "smooth_sandstone_slab", "smooth_quartz_slab",
            "chiseled_sandstone", "chiseled_quartz_block", "cut_sandstone", "quartz_bricks", "cut_sandstone_slab", "smooth_quartz_slab");

    private static String swap(String n, String root, String to) {
        if (root.equals(to)) return null;
        if (n.equals(root + "s")) return to + "s";
        for (String suf : new String[]{"_stairs", "_slab", "_wall"}) if (n.equals(root + suf)) return to + suf;
        return null;
    }

    /** Stamps the template on the lot (turned to face the street) and returns its height above the floor. */
    static int build(CityPlan plan, String type, int[] rect, int floor, int facing, Random r, boolean doorBack, boolean noTurn) {
        return build(plan, type, rect, floor, facing, r, doorBack, noTurn, null);
    }

    /** As above, each block state passed through {@code colour} (CITY-10 recolouring), null for the template's own. */
    static int build(CityPlan plan, String type, int[] rect, int floor, int facing, Random r, boolean doorBack, boolean noTurn, java.util.function.UnaryOperator<String> colour) {
        CityTemplates.Template t = template(type);
        Local l = new Local(rect, facing, floor);
        short[] c = t.cells;
        for (int i = 0; i < c.length; i += 4) {
            if (c[i + 2] >= l.d) continue;                  // CITY-7: a lot cut back to fit the block keeps its building, not all its yard
            int x = l.x(c[i], c[i + 2]), z = l.z(c[i], c[i + 2]);
            Integer kind = plan.streetKind.get(CityPlan.cell(x, z));
            if (kind != null && kind != 1 && kind != 3) continue;   // a step, sill or eave never reaches over a carriageway or the square
            String st = CityTemplates.turn(CityTemplates.state(c[i + 3]), noTurn ? 0 : facing);
            l.set(plan, c[i], c[i + 1], c[i + 2], colour == null ? st : colour.apply(st));
        }
        if (doorBack) {                                 // the test mutation: the door on the back wall, the front one walled up
            String wall = "minecraft:bricks";
            l.set(plan, t.doorX, t.doorY, t.doorZ, wall);
            l.set(plan, t.doorX, t.doorY + 1, t.doorZ, wall);
        }
        return t.h;
    }

    /**
     * CITY-43 (v50): the template's patch (CityLights: lamps where it is dark inside, what would fall turned, chained or taken away)
     * stamped over a house {@link #build} has just stamped, the same way (turned with the lot, recoloured, cut back with it, never
     * over a carriageway); returns the cells written.
     */
    static int patch(CityPlan plan, String type, int[] rect, int floor, int facing, boolean noTurn, java.util.function.UnaryOperator<String> colour) {
        CityTemplates.Template t = template(type);
        CityLights.Patch p = CityLights.patch(t);
        Local l = new Local(rect, facing, floor);
        int n = 0;
        for (int i = 0; i < p.at.size(); i++) {
            int[] c = p.at.get(i);
            if (c[2] >= l.d) continue;
            int x = l.x(c[0], c[2]), z = l.z(c[0], c[2]);
            Integer kind = plan.streetKind.get(CityPlan.cell(x, z));
            if (kind != null && kind != 1 && kind != 3) continue;
            String st = CityTemplates.turn(p.states.get(i), noTurn ? 0 : facing);
            l.set(plan, c[0], c[1], c[2], colour == null ? st : colour.apply(st));
            n++;
        }
        return n;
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
