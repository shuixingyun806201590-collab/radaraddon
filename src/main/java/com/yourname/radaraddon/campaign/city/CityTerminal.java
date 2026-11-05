package com.yourname.radaraddon.campaign.city;

import static com.yourname.radaraddon.campaign.city.CityAirport.*;

/**
 * CITY-23 (user 11-04 "正好把航站楼里面的内购做一下", "这个内饰有点太简单了 你学习一下网上的建筑教程", then "怎么感觉你这些学的跟十几年前的
 * 一样"): the terminal within, in the Art Deco of Tempelhof (1936-41) and with the blocks of 1.17-1.20 that today's builders use rather
 * than the classic stair-chair furniture: a terrazzo floor of calcite with deepslate lines and copper studs, a black-and-copper band down
 * the axis with froglight panels let into it; a coffered ceiling whose coffers are lit froglight panels, a copper cornice; pillars on
 * deepslate plinths with copper bands and copper capitals; sunburst pendants of froglight and end rods; lantern sconces on copper
 * brackets; blackstone counters with quartz tops and copper kickplates; departure boards framed in copper, their split-flap dots ochre
 * froglights; moss planters with flowering azaleas; galleries with iron balustrades on copper ledges and a reading nook of chiseled
 * bookshelves; a parquet restaurant with a copper bar, lightning-rod stools, brewing-stand bottles and candlelit tables; offices with
 * chiseled bookshelves and lecterns. The light comes in three layers (tutorial practice: ambient, task, accent): coffer panels, desk and
 * table lamps, pendants and floor panels. Hanging signs and decorated pots are left out: their look is drawn by block-entity renderers,
 * which the preview renderer cannot check. Nothing newer than 1.20.1 (the pack's version: no copper bulbs, grates, tuff bricks, shelves).
 * Top-level (project rule), static: it writes through the airport's own frame.
 * <p>
 * Orientation, as the 1.20.1 block models have it: a stair's {@code facing} is its high side (the way up; a seat's back); an end rod
 * points along its {@code facing}; a chiseled bookshelf shows its books toward its {@code facing}.
 */
final class CityTerminal {
    private CityTerminal() {}

    static final String CALCITE = "minecraft:calcite", LINE = "minecraft:polished_deepslate", BORDER = "minecraft:deepslate_tiles";
    static final String COPPER = "minecraft:waxed_cut_copper", BLACK = "minecraft:polished_blackstone", BLACK_BRICKS = "minecraft:polished_blackstone_bricks";
    static final String FROG = "minecraft:pearlescent_froglight[axis=y]", OCHRE = "minecraft:ochre_froglight[axis=y]", QUARTZ = "minecraft:smooth_quartz";
    static final String TOP_SLAB = "_slab[type=top,waterlogged=false]", BOTTOM_SLAB = "_slab[type=bottom,waterlogged=false]";
    static final String LANTERN = "minecraft:lantern[hanging=false,waterlogged=false]", HANGING = "minecraft:lantern[hanging=true,waterlogged=false]";
    static final String CHAIN = "minecraft:chain[axis=y,waterlogged=false]";

    /** The world facing of local direction (da, db). */
    static String dir(CityAirport ap, int da, int db) {
        return facing(ap.ux * da + ap.vx * db, ap.uz * da + ap.vz * db);
    }

    static String stair(String block, String facing, boolean top) {
        return "minecraft:" + block + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + ",shape=straight,waterlogged=false]";
    }

    static String axis(CityAirport ap, boolean alongA) {
        return (alongA ? ap.ux != 0 : ap.vx != 0) ? "x" : "z";
    }

    /** A chiseled bookshelf showing toward {@code facing}, its six slots filled or not by a pattern from {@code seed}. */
    static String shelf(String facing, int seed) {
        StringBuilder sb = new StringBuilder("minecraft:chiseled_bookshelf[facing=" + facing);
        for (int i = 0; i < 6; i++) sb.append(",slot_").append(i).append("_occupied=").append(Math.floorMod(seed * 7 + i * 3, 5) != 0);
        return sb.append(']').toString();
    }

    /** The first row of the entrance hall at a (the band's town face lies just before it). */
    static int hallRow(int a) {
        int b = 0;
        while (b < ENT_B1 && rad(a, b) < R + DEPTH) b++;
        return b;
    }

    /** The hall's four pillars, 2 x 2 at b 106..107. */
    static final int[] PILLARS = {(int) AC - 14, (int) AC - 7, (int) AC + 6, (int) AC + 13};

    static boolean pillar(int a, int b) {
        if (b < 106 || b > 107) return false;
        for (int pa : PILLARS) if (a >= pa && a <= pa + 1) return true;
        return false;
    }

    /** An Art Deco sunburst pendant on a chain from the ceiling at k top: a copper cap, a froglight, end rods radiating round and down. */
    static void pendant(CityAirport ap, CityPlan plan, int a, int b, int hub, int top) {
        int f = ap.floor;
        for (int k = hub + 2; k < top; k++) ap.put(plan, a, b, f + k, CHAIN);
        ap.put(plan, a, b, f + hub + 1, COPPER);
        ap.put(plan, a, b, f + hub, FROG);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) ap.put(plan, a + d[0], b + d[1], f + hub, "minecraft:end_rod[facing=" + dir(ap, d[0], d[1]) + "]");
        ap.put(plan, a, b, f + hub - 1, "minecraft:end_rod[facing=down]");
    }

    /** A bench of stairs from a0 to a1 at b, its back toward local (0, back), a blackstone post with a lantern at each end. */
    static void bench(CityAirport ap, CityPlan plan, int a0, int a1, int b, int back) {
        int f = ap.floor;
        for (int a = a0; a <= a1; a++) ap.put(plan, a, b, f, stair("dark_oak", dir(ap, 0, back), false));
        for (int a : new int[]{a0 - 1, a1 + 1}) { ap.put(plan, a, b, f, "minecraft:polished_blackstone_wall"); ap.put(plan, a, b, f + 1, LANTERN); }
    }

    // ------------------------------------------------------------------ the entrance hall

    static void hall(CityAirport ap, CityPlan plan, CityAirport.Built out) {
        int f = ap.floor, ac = (int) AC, top = ENT_TOP;
        // the terrazzo floor: calcite, deepslate lines on the ceiling's grid with copper studs where they cross, a deepslate border; the
        // axis a black band edged in copper with froglight panels let into it
        for (int a = ENT_A0 + 1; a < ENT_A1; a++)
            for (int b = 0; b < ENT_B1; b++) {
                if (!entrance(a, b)) continue;
                boolean border = a == ENT_A0 + 1 || a == ENT_A1 - 1 || b == ENT_B1 - 1 || b == hallRow(a);
                boolean la = Math.floorMod(a - ac, 5) == 0, lb = Math.floorMod(b - 100, 5) == 0;
                String id = border ? BORDER : la && lb ? COPPER : la || lb ? LINE : CALCITE;
                if (Math.abs(a - ac) == 1) id = COPPER;
                if (a == ac) id = Math.floorMod(b - 100, 5) == 2 ? FROG : BLACK;
                ap.put(plan, a, b, f - 1, id);
            }
        ap.mark(out, "floor band", ac, 108, -1, BLACK);
        ap.mark(out, "floor light", ac, 107, -1, FROG);
        ap.mark(out, "floor light", ac, 112, -1, FROG);
        // the coffered ceiling: beams a block deep on the grid, each coffer's middle a 2 x 2 froglight panel; a copper cornice round the walls
        for (int a = ENT_A0 + 1; a < ENT_A1; a++)
            for (int b = 0; b < ENT_B1; b++) {
                if (!entrance(a, b)) continue;
                int oa = Math.floorMod(a - ac, 5), ob = Math.floorMod(b - 100, 5);
                if (oa == 0 || ob == 0) ap.put(plan, a, b, f + top - 1, STONE);
                else if ((oa == 2 || oa == 3) && (ob == 2 || ob == 3) && !pillar(a, b)) {
                    ap.put(plan, a, b, f + top - 1, FROG);
                    if (oa == 2 && ob == 2) ap.mark(out, "coffer light", a, b, top - 1, FROG);
                } else ap.put(plan, a, b, f + top - 1, CityPlan.AIR);
                int wa = a == ENT_A0 + 1 ? -1 : a == ENT_A1 - 1 ? 1 : 0, wb = b == ENT_B1 - 1 ? 1 : b == hallRow(a) ? -1 : 0;
                if ((wa != 0) != (wb != 0)) ap.put(plan, a, b, f + top - 2, stair("waxed_cut_copper", dir(ap, wa, wb), true));
            }
        // the pillars: deepslate plinths in a ring of deepslate stairs, a copper band over them and under the capitals, copper capitals
        for (int pa : PILLARS) {
            for (int a = pa; a <= pa + 1; a++)
                for (int b = 106; b <= 107; b++)
                    for (int k = 0; k < top; k++) ap.put(plan, a, b, f + k, k == 0 ? LINE : k == 1 || k == top - 4 ? COPPER : k >= top - 3 ? "minecraft:chiseled_sandstone" : STONE);
            for (int i = 0; i <= 1; i++)
                for (int[] c : new int[][]{{pa + i, 105, 0, 1}, {pa + i, 108, 0, -1}, {pa - 1, 106 + i, 1, 0}, {pa + 2, 106 + i, -1, 0}}) {
                    ap.put(plan, c[0], c[1], f, stair("polished_deepslate", dir(ap, c[2], c[3]), false));
                    ap.put(plan, c[0], c[1], f + top - 3, stair("waxed_cut_copper", dir(ap, c[2], c[3]), true));
                }
            ap.mark(out, "hall pillar", pa, 106, 1, COPPER);
            ap.mark(out, "pillar capital", pa, 105, top - 3, stair("waxed_cut_copper", dir(ap, 0, 1), true));
        }
        // sunburst pendants between the pillars, hung from the beams
        for (int a : new int[]{ac - 10, ac, ac + 10}) {
            pendant(ap, plan, a, 104, 13, top - 1);
            ap.mark(out, "pendant", a, 104, 13, FROG);
        }
        // sconces on the side walls over the galleries: a lantern on a copper bracket
        for (int b = 101; b <= 112; b += 3)
            for (int side = 0; side < 2; side++) {
                int a = side == 0 ? ENT_A0 + 1 : ENT_A1 - 1;
                ap.put(plan, a, b, f + 10, "minecraft:waxed_cut_copper" + TOP_SLAB);
                ap.put(plan, a, b, f + 11, LANTERN);
                ap.mark(out, "hall sconce", a, b, 11, LANTERN);
            }
        // planters of moss with flowering azaleas between the doors
        for (int d : new int[]{-6, -2, 2, 6}) {
            ap.put(plan, ac + d, ENT_B1 - 1, f, "minecraft:moss_block");
            ap.put(plan, ac + d, ENT_B1 - 1, f + 1, "minecraft:flowering_azalea");
            ap.mark(out, "planter", ac + d, ENT_B1 - 1, 1, "minecraft:flowering_azalea");
        }
        galleries(ap, plan, out);
        counters(ap, plan, out);
        // benches in two rows facing the way into the band, backs to the doors, lamp posts at their ends, clear of the doors' way in
        for (int b : new int[]{110, 112})
            for (int a0 : new int[]{ac - 15, ac + 10}) {
                bench(ap, plan, a0, a0 + 5, b, 1);
                ap.mark(out, "bench", a0, b, 0, stair("dark_oak", dir(ap, 0, 1), false));
            }
    }

    /** The galleries: stone stairs up from by the doors on a solid stringer with an iron balustrade, a plank floor with a copper ledge and
     *  iron balustrade on the hall side; a reading nook (chiseled bookshelves, two armchairs, a candle on a little table), a floor lamp. */
    static void galleries(CityAirport ap, CityPlan plan, CityAirport.Built out) {
        int f = ap.floor;
        String up = dir(ap, 0, -1);
        for (int side = 0; side < 2; side++) {
            int s0 = side == 0 ? ENT_A0 + 1 : ENT_A1 - 2, rail = side == 0 ? ENT_A0 + 3 : ENT_A1 - 3, edge = side == 0 ? ENT_A0 + 4 : ENT_A1 - 4;
            int wall = side == 0 ? ENT_A0 + 1 : ENT_A1 - 1, toWall = side == 0 ? -1 : 1;
            String step = stair("smooth_sandstone", up, false);
            for (int i = 0; i <= 6; i++) {
                int b = ENT_B1 - 1 - i;
                for (int a = s0; a <= s0 + 1; a++) {
                    for (int k = 0; k < i; k++) ap.put(plan, a, b, f + k, STONE);
                    ap.put(plan, a, b, f + i, step);
                }
                for (int k = 0; k < i; k++) ap.put(plan, rail, b, f + k, STONE);
                ap.put(plan, rail, b, f + i, "minecraft:waxed_cut_copper" + BOTTOM_SLAB);
                ap.put(plan, rail, b, f + i + 1, "minecraft:iron_bars");
                ap.mark(out, "gallery stair", s0, b, i, step);
            }
            for (int b = 0; b <= ENT_B1 - 8; b++) {
                if (!entrance(s0, b)) continue;
                for (int a = Math.min(s0, rail); a <= Math.max(s0 + 1, rail); a++) ap.put(plan, a, b, f + 6, "minecraft:dark_oak_planks");
                ap.put(plan, edge, b, f + 6, "minecraft:waxed_cut_copper" + TOP_SLAB);
                ap.put(plan, edge, b, f + 7, "minecraft:iron_bars");
            }
            ap.put(plan, rail, ENT_B1 - 8, f + 7, "minecraft:iron_bars");
            ap.mark(out, "gallery", s0, ENT_B1 - 8, 6, "minecraft:dark_oak_planks");
            // the reading nook against the side wall: shelves, armchairs (backs to the wall), a candle on a little table between them
            String inward = dir(ap, -toWall, 0);
            for (int b : new int[]{101, 105})
                for (int k = 7; k <= 8; k++) ap.put(plan, wall, b, f + k, shelf(inward, b + k + side));
            ap.mark(out, "reading nook", wall, 101, 7, shelf(inward, 101 + 7 + side));
            for (int b : new int[]{102, 104}) {
                String chair = stair("dark_oak", dir(ap, toWall, 0), false);
                ap.put(plan, wall, b, f + 7, chair);
                ap.mark(out, "gallery armchair", wall, b, 7, chair);
            }
            ap.put(plan, wall, 103, f + 7, "minecraft:dark_oak_fence");
            ap.put(plan, wall, 103, f + 8, "minecraft:candle[candles=3,lit=true,waterlogged=false]");
            ap.put(plan, rail, hallRow(rail) + 1, f + 7, "minecraft:polished_blackstone_wall");   // a floor lamp
            ap.put(plan, rail, hallRow(rail) + 1, f + 8, LANTERN);
        }
    }

    /** Check-in counters either side of the way: blackstone with quartz tops and copper kickplates, the clerks' chairs behind; departure
     *  boards over them on the band's face, framed in copper, ochre froglights as their split-flap letters; the clock over the way. */
    static void counters(CityAirport ap, CityPlan plan, CityAirport.Built out) {
        int f = ap.floor, ac = (int) AC;
        for (int c0 : new int[]{ac - 14, ac + 7}) {
            for (int a = c0; a <= c0 + 7; a++) {
                ap.put(plan, a, 102, f, BLACK_BRICKS);
                ap.put(plan, a, 102, f + 1, "minecraft:smooth_quartz" + BOTTOM_SLAB);
                ap.put(plan, a, 103, f, "minecraft:waxed_cut_copper" + BOTTOM_SLAB);
                if (Math.floorMod(a - c0, 2) == 1) {
                    String chair = stair("dark_oak", dir(ap, 0, -1), false);
                    ap.put(plan, a, 101, f, chair);
                    ap.mark(out, "counter chair", a, 101, 0, chair);
                }
                int bf = hallRow(a) - 1;
                for (int k = 10; k <= 13; k++) ap.put(plan, a, bf, f + k, k == 10 || k == 13 ? COPPER : Math.floorMod(a + k, 2) == 0 ? OCHRE : "minecraft:black_concrete");
            }
            ap.mark(out, "check-in counter", c0, 102, 0, BLACK_BRICKS);
            ap.mark(out, "departure board", c0, hallRow(c0) - 1, 10, COPPER);
        }
        // the clock: a quartz face in a copper surround, blackstone hands
        for (int a = ac - 1; a <= ac + 1; a++)
            for (int k = 14; k <= 16; k++) {
                boolean corner = a != ac && k != 15, middle = a == ac && k == 15;
                ap.put(plan, a, hallRow(a) - 1, f + k, corner ? COPPER : middle || a == ac && k == 16 ? BLACK : QUARTZ);
            }
        ap.mark(out, "clock", ac, hallRow(ac) - 1, 15, BLACK);
    }

    // ------------------------------------------------------------------ the band: concourse, offices, hangars

    /**
     * The band within: offices with desks (a chair before each, a lamp on every other), chiseled bookshelves, bookshelves and cabinets with
     * azaleas on each floor; hangars with workbenches, crates, oil drums, an anvil and a smithing table, lamps on chains; in the concourse
     * behind the hall customs desks like the counters either side of the way, benches before the gate, froglight pendants on chains.
     */
    static void furnishBand(CityAirport ap, CityPlan plan, CityAirport.Built out, int a, int b, double r, double s, int col, boolean concourse) {
        int f = ap.floor, c8 = Math.floorMod(col, 8);
        String desk = "minecraft:dark_oak" + TOP_SLAB, up = dir(ap, 0, -1), back = dir(ap, 0, 1);
        if (r >= R + 10.5) {                                                       // offices
            for (int base : concourse ? new int[]{11} : new int[]{0, 6, 11}) {
                if (r >= R + 12 && r < R + 13 && (c8 == 2 || c8 == 3)) {
                    ap.put(plan, a, b, f + base, desk);
                    if (c8 == 2) ap.mark(out, "office desk", a, b, base, desk);
                    if (c8 == 3) { ap.put(plan, a, b, f + base + 1, LANTERN); ap.mark(out, "desk lamp", a, b, base + 1, LANTERN); }
                }
                if (r >= R + 11 && r < R + 12 && c8 == 2) {                         // a chair before the desk
                    String chair = stair("dark_oak", up, false);
                    ap.put(plan, a, b, f + base, chair);
                    ap.mark(out, "office chair", a, b, base, chair);
                }
                if (r >= R + 13.5 && (c8 == 5 || c8 == 6)) {
                    for (int k = 0; k <= 1; k++) ap.put(plan, a, b, f + base + k, c8 == 5 ? shelf(up, col + base + k) : "minecraft:bookshelf");
                    if (c8 == 5) ap.mark(out, "chiseled shelf", a, b, base, shelf(up, col + base));
                }
                if (r >= R + 13.5 && c8 == 7) { ap.put(plan, a, b, f + base, "minecraft:barrel[facing=up,open=false]"); ap.put(plan, a, b, f + base + 1, "minecraft:potted_azalea_bush"); }
            }
            if (concourse && r >= R + 12 && r < R + 13 && Math.abs(s) >= 6 && Math.abs(s) <= 16) {   // customs, either side of the way
                ap.put(plan, a, b, f, BLACK_BRICKS);
                ap.put(plan, a, b, f + 1, "minecraft:smooth_quartz" + BOTTOM_SLAB);
                if (Math.abs(Math.abs(s) - 10) < 0.5) ap.mark(out, "customs desk", a, b, 0, BLACK_BRICKS);
            }
            if (concourse && r >= R + 13 && r < R + 14 && Math.abs(s) >= 6 && Math.abs(s) <= 16 && Math.floorMod(col, 3) == 0)
                ap.put(plan, a, b, f, stair("dark_oak", back, false));                // the officers' chairs
        } else if (r < R + 9) {                                                    // hangars
            if (concourse) {
                if (r >= R + 3 && r < R + 4 && Math.abs(s) >= 6 && Math.abs(s) <= 14) {   // benches before the gate, backs to the offices
                    String seat = stair("dark_oak", back, false);
                    ap.put(plan, a, b, f, seat);
                    if (Math.abs(Math.abs(s) - 10) < 0.5) ap.mark(out, "concourse bench", a, b, 0, seat);
                }
                if (r >= R + 5 && r < R + 6 && Math.floorMod(col, 6) == 3) {           // froglight pendants on chains from the roof
                    for (int k = 11; k < BAND_TOP; k++) ap.put(plan, a, b, f + k, CHAIN);
                    ap.put(plan, a, b, f + 10, FROG);
                }
                return;
            }
            if (r >= R + 7.5) {                                                    // along the wall: the workshop
                String id = switch (c8) {
                    case 1 -> "minecraft:crafting_table";
                    case 2 -> "minecraft:spruce_planks";
                    case 3 -> "minecraft:barrel[facing=up,open=false]";
                    case 6 -> "minecraft:anvil[facing=" + dir(ap, 1, 0) + "]";
                    case 7 -> "minecraft:smithing_table";
                    default -> null;
                };
                if (id != null) {
                    ap.put(plan, a, b, f, id);
                    if (c8 == 2 || c8 == 3) ap.put(plan, a, b, f + 1, id);                 // crates, oil drums two high
                    if (c8 == 1) ap.mark(out, "hangar workbench", a, b, 0, id);
                    if (c8 == 3) ap.mark(out, "oil drums", a, b, 1, id);
                }
            }
            if (r >= R + 4 && r < R + 5 && c8 == 4) {
                ap.put(plan, a, b, f + BAND_TOP - 1, CHAIN);
                ap.put(plan, a, b, f + BAND_TOP - 2, HANGING);
            }
        }
    }

    /** A ladder up the offices' three floors at each of six arc lengths, against the wall between hangar and offices (the curved band
     *  has no room for a flight of stairs). */
    static void ladders(CityAirport ap, CityPlan plan, CityAirport.Built out) {
        for (int t : new int[]{-90, -58, -26, 22, 54, 86})
            search:
            for (int a = 0; a <= LEN; a++)
                for (int b = 1; b <= COURT_B1; b++) {
                    double r = rad(a, b), s = arc(a, b), rw = rad(a, b - 1);
                    if (!band(a, b) || r < R + 10.5 || r >= R + 11.5 || (int) Math.floor(s) != t || !band(a, b - 1) || rw < R + 9 || rw >= R + 10.5) continue;
                    String id = "minecraft:ladder[facing=" + dir(ap, 0, 1) + ",waterlogged=false]";
                    for (int k = 0; k <= 10; k++) ap.put(plan, a, b, ap.floor + k, id);
                    ap.mark(out, "office ladder", a, b, 0, id);
                    break search;
                }
    }

    /** The concourse: the hall's black-and-copper band on through the band to the gate, froglight panels let into it; over the gate inside
     *  a board like the departure boards. */
    static void concourse(CityAirport ap, CityPlan plan, CityAirport.Built out) {
        int f = ap.floor, ac = (int) AC;
        for (int a = ENT_A0 + 2; a <= ENT_A1 - 2; a++)                              // the hall's terrazzo on through the concourse
            for (int b = 0; b <= COURT_B1; b++) {
                if (!band(a, b)) continue;
                boolean la = Math.floorMod(a - ac, 5) == 0, lb = Math.floorMod(b - 100, 5) == 0;
                ap.put(plan, a, b, f - 1, Math.abs(a - ac) <= 1 ? (a != ac ? COPPER : Math.floorMod(b - 100, 5) == 2 ? FROG : BLACK) : la && lb ? COPPER : la || lb ? LINE : CALCITE);
            }
        for (int a = 0; a <= LEN; a++)
            for (int b = 0; b <= COURT_B1; b++) {
                if (!band(a, b) || rad(a, b) >= R + 1.5 || Math.abs(arc(a, b)) >= 6) continue;
                for (int k = 6; k <= 8; k++) ap.put(plan, a, b, f + k, k != 7 ? COPPER : Math.floorMod(a, 2) == 0 ? OCHRE : "minecraft:black_concrete");
            }
        ap.mark(out, "gate board", ac, (int) Math.round(BC + R), 6, COPPER);
    }

    // ------------------------------------------------------------------ the wings

    /** A door from the hall into each wing, under the galleries. The west wing a restaurant on a parquet floor: a copper-topped bar with
     *  lightning-rod stools, a back bar of barrels with bottles and candles, candlelit tables with four chairs each under pendant lamps,
     *  the kitchen (stove, oven, a sink with its tap under a copper hood). The east wing offices: a reception counter, desks with chairs and
     *  lamps, lecterns, chiseled bookshelves and cabinets on the outer wall. */
    static void wings(CityAirport ap, CityPlan plan, CityAirport.Built out) {
        int f = ap.floor, door = 103;
        for (int side = 0; side < 2; side++) {
            int wall = side == 0 ? ENT_A0 : ENT_A1, open = side == 0 ? ENT_A0 - 1 : ENT_A1 + 1;
            String d = "minecraft:dark_oak_door[facing=" + dir(ap, side == 0 ? -1 : 1, 0) + ",half=";
            ap.put(plan, wall, door, f, d + "lower,hinge=left,open=false,powered=false]");
            ap.put(plan, wall, door, f + 1, d + "upper,hinge=left,open=false,powered=false]");
            ap.put(plan, open, door, f, CityPlan.AIR);
            ap.put(plan, open, door, f + 1, CityPlan.AIR);
            ap.mark(out, "wing door", wall, door, 0, d + "lower,hinge=left,open=false,powered=false]");
        }
        int w0 = ENT_A0 - WING + 1, w1 = ENT_A0 - 2, e0 = ENT_A1 + 2, e1 = ENT_A1 + WING - 1;   // the floors: a 136..143 and 187..194
        for (int b = 0; b <= COURT_B1 - 3; b++)                                     // parquet in both wings
            for (int[] r : new int[][]{{w0, w1}, {e0, e1}})
                for (int a = r[0]; a <= r[1]; a++)
                    if (wing(a, b)) ap.put(plan, a, b, f - 1, Math.floorMod(a + b, 2) == 0 ? "minecraft:dark_oak_planks" : "minecraft:spruce_planks");
        String stool = "minecraft:spruce_trapdoor[facing=" + dir(ap, 0, 1) + ",half=bottom,open=false,powered=false,waterlogged=false]";
        for (int b = 100; b <= 104; b++) {                                          // the bar
            ap.put(plan, w0, b, f, "minecraft:barrel[facing=" + dir(ap, 1, 0) + ",open=false]");
            ap.put(plan, w0, b, f + 1, b % 2 == 0 ? "minecraft:brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]" : "minecraft:candle[candles=2,lit=true,waterlogged=false]");
            ap.put(plan, w0 + 2, b, f, BLACK_BRICKS);
            ap.put(plan, w0 + 2, b, f + 1, "minecraft:waxed_cut_copper" + BOTTOM_SLAB);
            if (b % 2 == 0) {
                ap.put(plan, w0 + 3, b, f, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]");
                ap.put(plan, w0 + 3, b, f + 1, stool);
                ap.mark(out, "bar stool", w0 + 3, b, 1, stool);
            }
        }
        ap.mark(out, "bar", w0 + 2, 102, 0, BLACK_BRICKS);
        for (int b = 107; b <= COURT_B1 - 8; b += 4)                                // tables of two, a candle, four chairs, a pendant over each
            for (int a : new int[]{w0 + 2, w1 - 2}) {
                for (int bb = b; bb <= b + 1; bb++) {
                    ap.put(plan, a, bb, f, "minecraft:dark_oak" + TOP_SLAB);
                    ap.put(plan, a - 1, bb, f, stair("dark_oak", dir(ap, -1, 0), false));
                    ap.put(plan, a + 1, bb, f, stair("dark_oak", dir(ap, 1, 0), false));
                }
                ap.put(plan, a, b, f + 1, "minecraft:candle[candles=3,lit=true,waterlogged=false]");
                ap.put(plan, a, b, f + 4, CHAIN);
                ap.put(plan, a, b, f + 3, HANGING);
                ap.mark(out, "restaurant table", a, b + 1, 0, "minecraft:dark_oak" + TOP_SLAB);
            }
        int kb = COURT_B1 - 3;                                                      // the kitchen at the far end
        String toward = dir(ap, 0, -1);
        ap.put(plan, w0, kb, f, "minecraft:smoker[facing=" + toward + ",lit=false]");
        ap.put(plan, w0 + 1, kb, f, "minecraft:furnace[facing=" + toward + ",lit=false]");
        ap.put(plan, w0 + 2, kb, f, "minecraft:water_cauldron[level=3]");
        ap.put(plan, w0 + 2, kb, f + 1, "minecraft:lever[face=wall,facing=" + toward + ",powered=false]");
        ap.put(plan, w0 + 3, kb, f, BLACK_BRICKS);
        ap.put(plan, w0 + 3, kb, f + 1, "minecraft:smooth_quartz" + BOTTOM_SLAB);
        for (int a = w0; a <= w0 + 1; a++) ap.put(plan, a, kb, f + 2, "minecraft:waxed_cut_copper" + BOTTOM_SLAB);   // the hood
        ap.mark(out, "kitchen", w0, kb, 0, "minecraft:smoker[facing=" + toward + ",lit=false]");
        // the east wing's offices
        for (int b = 100; b <= 104; b++) {
            ap.put(plan, e0 + 3, b, f, BLACK_BRICKS);
            ap.put(plan, e0 + 3, b, f + 1, "minecraft:smooth_quartz" + BOTTOM_SLAB);
        }
        String west = dir(ap, -1, 0);
        for (int b = 106; b <= COURT_B1 - 7; b += 3) {
            String desk = "minecraft:dark_oak" + TOP_SLAB, chair = stair("dark_oak", west, false);
            ap.put(plan, e0 + 3, b, f, desk);
            ap.put(plan, e0 + 3, b + 1, f, desk);
            ap.put(plan, e0 + 3, b + 1, f + 1, LANTERN);
            ap.put(plan, e0 + 2, b, f, chair);
            ap.put(plan, e0 + 5, b, f, "minecraft:lectern[facing=" + west + ",has_book=false,powered=false]");
            for (int k = 0; k <= 1; k++) ap.put(plan, e1, b, f + k, shelf(west, b + k));
            ap.put(plan, e1, b + 1, f, "minecraft:barrel[facing=" + west + ",open=false]");
            ap.put(plan, e1, b + 1, f + 1, "minecraft:potted_azalea_bush");
            ap.put(plan, e0 + 3, b, f + 4, CHAIN);
            ap.put(plan, e0 + 3, b, f + 3, HANGING);
            ap.mark(out, "wing desk", e0 + 3, b, 0, desk);
            ap.mark(out, "wing chair", e0 + 2, b, 0, chair);
        }
    }
}
