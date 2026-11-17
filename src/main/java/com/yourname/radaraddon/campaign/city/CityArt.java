package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import static com.yourname.radaraddon.campaign.city.CityGrand.AIR;
import static com.yourname.radaraddon.campaign.city.CityGrand.HANG;
import static com.yourname.radaraddon.campaign.city.CityGrand.LAMP;
import static com.yourname.radaraddon.campaign.city.CityGrand.PANE;

/**
 * CITY-44 (user 11-17 "还需要你做更多的美术建筑", after CITY-42's Stalingrad buildings): more
 * buildings of a city's set pieces, made as templates of kinds of their own (CityPlanner.grandFor places them with the big buildings):
 * <ul>
 * <li>{@link #GOTHIC}: a department store in the Gothic revival (Muir &amp; Mirrielees, Moscow 1908): dark brick piers, pointed
 * windows two storeys high, pinnacles on the parapet, a tower on its corner with a lookout room and a spire;</li>
 * <li>{@link #THEATRE}: a city theatre in the Soviet classicism of the 1930s: a portico of six columns under a pediment, the foyer
 * with a stair each side up to the circle, the stalls in red, the stage behind its curtain and the fly tower over it;</li>
 * <li>{@link #SPEC}: a block of the 1930s for the engineers (the House of Specialists, Stalingrad 1937): white, ribbon windows, the
 * stair a column of glass in each section, a corner window, a balcony to every flat at the back;</li>
 * <li>{@link #ELEVATOR}: a grain elevator (Stalingrad's, 1940): rows of concrete silos a third full of grain, a work house 45 high with a
 * stair to its top, the gallery over the silos;</li>
 * <li>{@link #SOBOR}: an Orthodox cathedral of the Russian revival: red brick with white trim, a bell tower over the door (its bell
 * in the open belfry, a tent roof and a gilt onion), the narthex, the nave under a drum and a gilt onion dome with four blue ones
 * round it, the iconostasis with its royal doors, candles, the altar in the apse.</li>
 * </ul>
 * As CityGrand's: lamps on every floor (and wherever a zombie could stand inside), wooden scissor stairs, doors with their way
 * clear; no wooden stair other than a staircase's, no roof stair (the roofs are flat, stepped in slabs and blocks, or domes).
 */
public final class CityArt {
    private CityArt() {}

    public static final String GOTHIC = "gothic", THEATRE = "theatre", SPEC = "spec", ELEVATOR = "elevator", SOBOR = "sobor";
    public static final String[] KINDS = {GOTHIC, THEATRE, SPEC, ELEVATOR, SOBOR};

    static List<CityTemplates.Template> templates(int first, ToIntFunction<String> palette) {
        List<CityTemplates.Template> out = new ArrayList<>();
        out.add(gothic().pack(first + out.size(), GOTHIC + ".mur", GOTHIC, palette));
        out.add(theatre().pack(first + out.size(), THEATRE + ".portico", THEATRE, palette));
        out.add(spec(3).pack(first + out.size(), SPEC + ".specialists.3", SPEC, palette));
        out.add(spec(2).pack(first + out.size(), SPEC + ".specialists.2", SPEC, palette));
        out.add(elevator().pack(first + out.size(), ELEVATOR + ".grain", ELEVATOR, palette));
        out.add(sobor().pack(first + out.size(), SOBOR + ".kazan", SOBOR, palette));
        // v50 (after the six, their indices and cells kept for the towns of v49): no solid mass a bomb's repair would take for ground
        // (CityRepair.kind: the blast bench, 11-17) - the silos' grain three deep, the pediment an attic, the great onion a vault
        out.add(elevator(2).pack(first + out.size(), ELEVATOR + ".grain.low", ELEVATOR, palette));
        out.add(theatre(true).pack(first + out.size(), THEATRE + ".portico.attic", THEATRE, palette));
        out.add(sobor(true).pack(first + out.size(), SOBOR + ".kazan.vault", SOBOR, palette));
        // CITY-45 (v50, the capital's): the theatre and the cathedral each behind a little square of its own
        out.add(square(theatre(true), SQUARE, false).pack(first + out.size(), THEATRE + ".square", THEATRE, palette));
        out.add(square(sobor(true), SQUARE, true).pack(first + out.size(), SOBOR + ".square", SOBOR, palette));
        return out;
    }

    /** CITY-45: how deep a showpiece's own square is. */
    public static final int SQUARE = 7;

    /**
     * CITY-45 (user 11-17 "234做了吧", item 4: the showpieces made the middle of a place): the building set back behind a square of
     * its own, {@code depth} rows: paved in a chequer, the way to the door down its middle clear (smooth stone), lamps on posts at its
     * corners and either side of its mouth, flower beds each side with a bench along them, and before the theatre two bronze figures
     * on plinths, before the cathedral a churchyard - birches in its corners, a low fence along the street but at the way in.
     */
    static CityGrand.Design square(CityGrand.Design src, int depth, boolean churchyard) {
        CityGrand.Design g = new CityGrand.Design(src.w, src.d + depth);
        for (java.util.Map.Entry<Long, String> e : src.c.at.entrySet()) { long k = e.getKey(); g.set((short) (k >> 32), (short) (k >> 16), (short) k + depth, e.getValue()); }
        for (long k : src.keep) g.keep((short) (k >> 32), (short) (k >> 16), (short) k + depth);
        g.doorX = src.doorX;
        g.doorZ = src.doorZ + depth;
        int W = src.w, a0 = g.doorX - 1, a1 = g.doorX + 2;              // the way: two either side of the door's two leaves
        for (int u = 0; u < W; u++)
            for (int v = 0; v < depth; v++) {
                boolean way = u >= a0 && u <= a1;
                g.set(u, -1, v, way ? "minecraft:smooth_stone" : u == 0 || u == W - 1 || v == 0 ? "minecraft:polished_andesite" : (u + v) % 2 == 0 ? "minecraft:stone_bricks" : "minecraft:polished_andesite");
                for (int y = 0; y <= 3; y++) g.set(u, y, v, AIR);
                if (way) for (int y = 0; y <= 2; y++) g.keep(u, y, v);
            }
        // flower beds either side of the way, a bench along each on the way's side
        int b0 = 3, b1 = a0 - 3, c0 = a1 + 3, c1 = W - 4;
        String[] flowers = {"minecraft:poppy", "minecraft:cornflower", "minecraft:oxeye_daisy", "minecraft:red_tulip", "minecraft:allium", "minecraft:azure_bluet"};
        for (int[] bed : new int[][]{{b0, b1}, {c0, c1}})
            for (int u = bed[0]; u <= bed[1]; u++)
                for (int v = 2; v <= depth - 3; v++) {
                    boolean rim = u == bed[0] || u == bed[1] || v == 2 || v == depth - 3;
                    g.set(u, -1, v, rim ? "minecraft:stone_bricks" : "minecraft:grass_block[snowy=false]");
                    if (rim) g.set(u, 0, v, "minecraft:stone_brick_slab[type=bottom,waterlogged=false]");
                    else if (!churchyard || (u + v) % 2 == 0) g.set(u, 0, v, flowers[Math.floorMod(u * 7 + v * 3, flowers.length)]);
                }
        for (int v = 2; v <= depth - 3; v++) {
            g.set(b1 + 2, 0, v, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
            g.set(c0 - 2, 0, v, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
        }
        // lamps on posts
        for (int[] at : new int[][]{{1, 1}, {W - 2, 1}, {1, depth - 2}, {W - 2, depth - 2}, {a0 - 1, 0}, {a1 + 1, 0}}) {
            g.set(at[0], 0, at[1], "minecraft:andesite_wall");
            g.set(at[0], 1, at[1], "minecraft:andesite_wall");
            g.set(at[0], 2, at[1], LAMP);
        }
        if (!churchyard) {                                              // two bronze figures on plinths before the portico
            for (int u : new int[]{a0 - 3, a1 + 3}) {
                int v = depth - 1;
                g.set(u, 0, v, "minecraft:polished_andesite");
                g.set(u, 1, v, "minecraft:chiseled_stone_bricks");
                g.set(u, 2, v, "minecraft:oxidized_cut_copper");
                g.set(u, 3, v, "minecraft:oxidized_copper");
            }
        } else {                                                        // the churchyard: birches in its corners, a fence along the street
            for (int u = 1; u < W - 1; u++) if (u < a0 - 1 || u > a1 + 1) g.set(u, 0, 0, "minecraft:spruce_fence");
            for (int[] t : new int[][]{{2, depth - 2}, {W - 3, depth - 2}}) {
                int tu = t[0], tv = t[1];
                g.set(tu, -1, tv, "minecraft:dirt");
                for (int y = 0; y <= 3; y++) g.set(tu, y, tv, "minecraft:birch_log[axis=y]");
                for (int du = -1; du <= 1; du++)
                    for (int dv = -1; dv <= 1; dv++)
                        for (int y = 3; y <= 5; y++) {
                            if (du == 0 && dv == 0 && y <= 3 || y == 5 && du != 0 && dv != 0) continue;
                            int u = tu + du, v = tv + dv;
                            if (u < 0 || u >= W || v < 0 || v >= depth || g.kept(u, y, v)) continue;
                            g.set(u, y, v, "minecraft:birch_leaves[distance=1,persistent=true,waterlogged=false]");
                        }
            }
        }
        return g;
    }

    static final String ROD = "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]";

    static String stairs(String id, String facing, boolean top) {
        return "minecraft:" + id + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + ",shape=straight,waterlogged=false]";
    }

    /** Furnish a floor's open cells away from the walls (not kept, not at a door): {@code pick} by place, every {@code every}. */
    interface Pick { String at(int u, int v); }

    // ------------------------------------------------------------------ the Gothic department store

    static CityGrand.Design gothic() {
        int W = 26, D = 18, H = 5, N = 5, T = 6;
        CityGrand.Design g = new CityGrand.Design(W, D);
        CityGrand.Plan in = (u, v) -> u >= 0 && v >= 0 && u < W && v < D;
        String wall = "minecraft:deepslate_bricks", trim = "minecraft:calcite", dark = "minecraft:polished_blackstone", base = "minecraft:polished_deepslate";
        int roof = N * H - 1;                                            // 24
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                boolean edge = CityGrand.out(in, u, v) >= 0;
                g.set(u, -1, v, edge ? base : (u + v) % 2 == 0 ? "minecraft:polished_andesite" : "minecraft:polished_blackstone_bricks");
                for (int k = 1; k <= N; k++) g.set(u, k * H - 1, v, edge ? (k == N ? trim : dark) : "minecraft:smooth_stone");
            }
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                int o = CityGrand.out(in, u, v);
                if (o < 0) continue;
                boolean corner = CityGrand.outs(in, u, v) >= 2, front = o == 0, back = o == 2;
                int a = o == 0 || o == 2 ? u : v, m = a % 4;
                boolean pier = corner || m == 0;
                for (int y = 0; y < roof; y++) {
                    int k = y / H, dy = y % H;
                    String s;
                    if (dy == H - 1) s = dark;                               // the slab's edge: a dark band
                    else if (pier) s = k == 0 ? base : wall;
                    else if (k == 0) s = dy == 0 ? base : back && m != 2 ? wall : PANE;   // shop windows; the back plainer
                    else if (dy == 3 && m != 2 && (o == 0 || o == 2)) s = stairs("deepslate_brick", m == 1 ? "west" : "east", true);   // a pointed head
                    else if (dy == 3 && m != 2) s = stairs("deepslate_brick", m == 1 ? "north" : "south", true);
                    else s = dy == 0 ? wall : PANE;                          // three lights between the piers
                    g.set(u, y, v, s);
                }
                // the parapet: crenels between the piers, a pinnacle on each pier of the front
                g.set(u, roof + 1, v, pier || a % 2 == 0 ? wall : "minecraft:deepslate_brick_slab[type=bottom,waterlogged=false]");
                if (pier && front) { g.set(u, roof + 2, v, "minecraft:deepslate_brick_wall"); g.set(u, roof + 3, v, ROD); }
            }
        // the corner tower: its walls on up over the roof, a lookout room (lit, its door onto the roof), filled above, a spire
        int tTop = roof + 12;                                            // 36
        for (int u = 0; u < T; u++)
            for (int v = 0; v < T; v++) {
                boolean edge = u == 0 || v == 0 || u == T - 1 || v == T - 1;
                for (int y = roof + 1; y <= tTop; y++) {
                    String s;
                    if (y <= roof + 4 && !edge) s = AIR;                         // the room
                    else if (!edge) s = wall;                                     // filled above it
                    else if ((u == 2 || u == 3 || v == 2 || v == 3) && (y == roof + 2 || y == roof + 3) && (u == 0 || v == 0)) s = PANE;
                    else if ((u == 2 || u == 3 || v == 2 || v == 3) && y >= roof + 7 && y <= roof + 9) s = dark;   // blind lancets
                    else s = (u == 0 || u == T - 1) && (v == 0 || v == T - 1) ? trim : wall;
                    g.set(u, y, v, s);
                }
                if (edge && (u + v) % 2 == 0) g.set(u, tTop + 1, v, wall);      // crenels
                if ((u == 0 || u == T - 1) && (v == 0 || v == T - 1)) { g.set(u, tTop + 2, v, "minecraft:deepslate_brick_wall"); g.set(u, tTop + 3, v, ROD); }
            }
        for (int y = tTop + 1; y <= tTop + 2; y++) for (int u = 1; u <= 4; u++) for (int v = 1; v <= 4; v++) g.set(u, y, v, "minecraft:deepslate_tiles");
        for (int y = tTop + 3; y <= tTop + 9; y++) for (int u = 2; u <= 3; u++) for (int v = 2; v <= 3; v++) g.set(u, y, v, "minecraft:deepslate_tiles");
        for (int y = tTop + 10; y <= tTop + 12; y++) g.set(2, y, 2, ROD);
        g.set(2, roof + 4, 2, HANG);
        g.door(T - 1, roof + 1, 3, 1, 1, "spruce");
        // the doors: two leaves in the middle of the front (past the tower), glass over them
        int dx = 13;
        g.doorX = dx;
        g.door(dx, 0, 0, 0, 2, "dark_oak");
        for (int y = 2; y <= 3; y++) { g.set(dx, y, 0, PANE); g.set(dx + 1, y, 0, PANE); }
        // the stair at the far end, to the roof, its house there with a door onto the roof
        int[] up = CityGrand.scissor(g, W - 3, W - 2, W - 4, 4, 0, H, N);
        for (int u = W - 4; u <= W - 1; u++)
            for (int v = 3; v <= 11; v++) {
                boolean edge = u == W - 4 || u == W - 1 || v == 3 || v == 11;
                for (int y = roof + 1; y <= roof + 3; y++) if (edge) g.set(u, y, v, wall); else if (g.get(u, y, v) == null) g.set(u, y, v, AIR);
                g.set(u, roof + 4, v, trim);
            }
        g.door(W - 4, roof + 1, up[1], 3, 1, "spruce");
        g.set(W - 2, roof + 3, 7, HANG);
        // inside: columns, counters, goods by the walls, lamps
        String[] goods = {"minecraft:barrel[facing=up,open=false]", "minecraft:chest[facing=south,type=single,waterlogged=false]", "minecraft:bookshelf", "minecraft:loom[facing=north]",
                "minecraft:brewing_stand[has_bottle_0=false,has_bottle_1=false,has_bottle_2=false]", "minecraft:potted_azalea_bush", "minecraft:red_wool", "minecraft:cartography_table"};
        for (int k = 0; k < N; k++) {
            int l = k * H;
            for (int u = 1; u < W - 1; u++)
                for (int v = 1; v < D - 1; v++) {
                    if (u % 6 == 4 && v % 6 == 4) { for (int y = l; y <= l + H - 2; y++) if (!g.kept(u, y, v) && g.get(u, y, v) == null) g.set(u, y, v, "minecraft:polished_deepslate"); continue; }
                    if (u % 5 == 1 && v % 5 == 1) { CityGrand.lamp(g, u, l + H - 2, v); continue; }
                    boolean nearWall = u == 1 || v == 1 || u == W - 2 || v == D - 2;
                    if (v % 5 == 3 && u % 6 >= 1 && u % 6 <= 3 && !nearWall) g.put(u, l, v, u % 6 == 1 ? "minecraft:lectern[facing=north,has_book=false,powered=false]" : "minecraft:dark_oak_slab[type=top,waterlogged=false]");
                    else if (nearWall && v > 2 && (u + v + k) % 3 == 0) g.put(u, l, v, goods[(int) Math.floorMod(CityGrand.mix(0x60701CL + k, u, v), goods.length)]);
                }
        }
        return g;
    }

    // ------------------------------------------------------------------ the theatre

    static CityGrand.Design theatre() {
        return theatre(false);
    }

    /** {@code attic}: the pediment hollow behind its faces (each course but the top over an air gap under the next). */
    static CityGrand.Design theatre(boolean attic) {
        int W = 30, D = 24, P = 4;                                      // the portico: rows 0 .. 3; the house from row 4
        CityGrand.Design g = new CityGrand.Design(W, D);
        String wall = "minecraft:smooth_sandstone", trim = "minecraft:smooth_quartz", frieze = "minecraft:quartz_bricks", col = "minecraft:quartz_pillar[axis=y]",
                seat = stairs("red_nether_brick", "north", false), plank = "minecraft:dark_oak_planks", red = "minecraft:red_wool";
        int roof = 14, fly = 21;                                          // the house's roof slab; the fly tower's
        int foyer0 = P + 1, foyer1 = 9, hall0 = 10, stage0 = 18;
        // floors: the portico paved, the house's chequer; the circle and the upper foyer over the stalls' back (y = 4), their ceilings
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (v < P) { g.set(u, -1, v, (u + v) % 2 == 0 ? "minecraft:smooth_stone" : "minecraft:polished_andesite"); continue; }
                g.set(u, -1, v, (u + v) % 2 == 0 ? "minecraft:polished_diorite" : "minecraft:polished_andesite");
                boolean edge = u == 0 || u == W - 1 || v == P || v == D - 1;
                if (edge) continue;
                if (v <= hall0 + 1) g.set(u, 4, v, plank);                   // the upper foyer's floor and the circle
                if (v <= foyer1) g.set(u, 10, v, trim);                      // the upper foyer's ceiling
                if (v < stage0) g.set(u, roof, v, "minecraft:smooth_stone");
                if (v >= stage0) { g.set(u, 0, v, plank); g.set(u, fly, v, "minecraft:smooth_stone"); }   // the stage, a block up; the fly tower's roof
            }
        // the walls: the house to its roof, the fly tower higher (its front over the house's roof too); tall round-headed windows down
        // the sides; a balustrade round the roofs
        for (int u = 0; u < W; u++)
            for (int v = P; v < D; v++) {
                boolean side = u == 0 || u == W - 1, edge = side || v == P || v == D - 1;
                boolean flyFront = v == stage0 && !side;
                if (!edge && !flyFront) continue;
                int top = v >= stage0 ? fly : roof, bottom = flyFront ? roof : 0;
                boolean pilaster = side ? v % 3 == 1 : u % 4 == 2;
                for (int y = bottom; y <= top; y++) {
                    String s0 = y == 0 || y == top || pilaster ? trim : wall;
                    if (side && !pilaster && v >= hall0 && v < stage0 && y >= 5 && y <= 10) s0 = y == 10 ? stairs("smooth_sandstone", v % 3 == 2 ? "north" : "south", true) : PANE;
                    if (v == P && !pilaster && y >= 5 && y <= 8 && u >= 3 && u <= W - 4) s0 = PANE;   // the upper foyer's windows behind the columns
                    g.set(u, y, v, s0);
                }
                if (!flyFront && (v < stage0 || v == D - 1 || side)) g.set(u, top + 1, v, pilaster ? trim : "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
                if (side && v >= stage0) g.set(u, roof, v, trim);           // the cornice's line on round the fly tower
            }
        for (int u = 1; u < W - 1; u++) g.set(u, fly + 1, stage0, u % 4 == 2 ? trim : "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
        // the proscenium: the wall between the house and the stage over the curtain's opening; the curtain and its pelmet
        for (int u = 1; u < W - 1; u++)
            for (int y = 13; y < roof; y++) g.set(u, y, stage0, wall);
        for (int u = 2; u <= W - 3; u++)
            for (int y = 1; y <= 12; y++) {
                boolean panel = u <= 7 || u >= W - 8, pelmet = y >= 10;
                if (panel || pelmet) g.set(u, y, stage0, red);
            }
        for (int u : new int[]{1, W - 2}) for (int y = 1; y <= 12; y++) g.set(u, y, stage0, wall);
        for (int u = 4; u <= W - 5; u += 6) for (int v = stage0 + 2; v <= D - 3; v += 3) g.set(u, 1, v, LAMP);
        for (int u = 4; u <= W - 5; u += 6) g.set(u, fly - 1, D - 3, HANG);
        // the portico: six columns, the entablature, the pediment (stepped, its tympanum with a gilt star), lamps under it
        int[] cols = {4, 8, 12, 17, 21, 25};
        for (int c : cols) for (int y = 0; y <= 9; y++) g.set(c, y, 0, col);
        for (int u = 2; u <= W - 3; u++)
            for (int v = 0; v < P; v++) { g.set(u, 10, v, trim); g.set(u, 11, v, frieze); }
        for (int k = 0; k <= 6; k++)
            for (int u = 2 + 2 * k; u <= W - 3 - 2 * k; u++)
                for (int v = 0; v < P; v++) {
                    boolean rake = u == 2 + 2 * k || u == W - 3 - 2 * k;          // the raking cornice: a half step at each end of a course
                    g.set(u, 12 + k, v, rake ? "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]" : u <= 3 + 2 * k || u >= W - 4 - 2 * k || v > 0 ? trim : frieze);
                }
        if (attic)
            for (int k = 0; k <= 5; k++)
                for (int u = 4 + 2 * k; u <= W - 5 - 2 * k; u++) for (int v = 1; v < P - 1; v++) g.set(u, 12 + k, v, AIR);
        g.set(14, 14, 0, "minecraft:gold_block"); g.set(15, 14, 0, "minecraft:gold_block"); g.set(14, 15, 0, "minecraft:gold_block"); g.set(15, 15, 0, "minecraft:gold_block");
        for (int u : new int[]{6, 14, 23}) g.set(u, 9, 2, HANG);
        // the doors: three, the middle one of two leaves, under the portico
        g.doorX = 14;
        g.doorZ = P;
        g.door(14, 0, P, 0, 2, "dark_oak");
        g.door(8, 0, P, 0, 1, "dark_oak");
        g.door(21, 0, P, 0, 1, "dark_oak");
        for (int u : new int[]{8, 14, 15, 21}) for (int y = 2; y <= 3; y++) g.set(u, y, P, PANE);
        // the stairs up to the circle, one each side along the side walls (a flight each), the rail along the circle's edge
        CityGrand.scissor(g, 1, 2, 3, foyer0, 0, 5, 1);
        CityGrand.scissor(g, W - 2, W - 3, W - 4, foyer0, 0, 5, 1);
        for (int u = 4; u <= W - 5; u++) g.set(u, 5, hall0 + 2, "minecraft:dark_oak_fence");
        // the stalls (an aisle down the middle), the circle's two rows, the foyer's cloakroom and benches, the chandelier and lamps
        for (int v = hall0 + 3; v <= stage0 - 2; v += 2)
            for (int u = 3; u <= W - 4; u++) if (u < 13 || u > 16) g.put(u, 0, v, seat);
        for (int v = hall0; v <= hall0 + 1; v++) for (int u = 5; u <= W - 6; u++) if (u < 13 || u > 16) g.put(u, 5, v, seat);
        for (int u = 5; u <= 10; u++) g.put(u, 0, foyer0, "minecraft:dark_oak_slab[type=top,waterlogged=false]");
        for (int u = 19; u <= 24; u++) g.put(u, 0, foyer0, "minecraft:dark_oak_slab[type=top,waterlogged=false]");
        g.put(5, 0, foyer1, "minecraft:potted_azalea_bush");
        g.put(W - 6, 0, foyer1, "minecraft:potted_azalea_bush");
        for (int y = 11; y <= roof - 1; y++) g.set(14, y, 14, "minecraft:chain[axis=y,waterlogged=false]");
        g.set(14, 10, 14, HANG);
        for (int u = 5; u <= W - 6; u += 6) for (int v = hall0 + 2; v < stage0; v += 4) CityGrand.lamp(g, u, roof - 1, v);
        for (int u = 5; u <= W - 6; u += 6) { CityGrand.lamp(g, u, 3, foyer0 + 2); CityGrand.lamp(g, u, 3, hall0); CityGrand.lamp(g, u, 9, foyer0 + 2); }
        return g;
    }

    // ------------------------------------------------------------------ the House of Specialists

    static CityGrand.Design spec(int sections) {
        int S = 10, W = S * sections + 1, DB = 10, D = DB + 2, H = 4, K = 5;
        CityGrand.Design g = new CityGrand.Design(W, D);
        String white = "minecraft:white_concrete", band = "minecraft:light_gray_concrete", floor = "minecraft:birch_planks";
        int roof = K * H - 1;                                            // 19
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (v >= DB) { g.set(u, -1, v, "minecraft:smooth_stone"); continue; }   // the terrace behind
                boolean edge = u == 0 || v == 0 || u == W - 1 || v == DB - 1, party = u % S == 0;
                g.set(u, -1, v, edge ? band : floor);
                for (int k = 1; k <= K; k++) g.set(u, k * H - 1, v, edge ? band : k == K ? "minecraft:smooth_stone" : floor);
                if (!edge && !party) continue;
                for (int k = 0; k < K; k++)
                    for (int dy = 0; dy < H - 1; dy++) {
                        int y = k * H + dy, o = u % S;
                        String s = white;
                        if (edge && v == 0 && !party) {
                            if (o >= 5 && dy >= 1) s = PANE;                      // the flats' ribbon windows
                            if ((o == 1 || o == 2)) s = "minecraft:glass";        // the stair's column of glass
                        } else if (edge && v == DB - 1 && !party && dy >= 1 && (o == 5 || o == 6 || o == 8 || o == 9 || o == 2)) s = PANE;
                        else if (edge && u == W - 1 && v <= 3 && dy >= 1) s = PANE;   // the corner window round the east end
                        else if (edge && u == 0 && (v == 3 || v == 6) && dy >= 1) s = PANE;
                        g.set(u, y, v, s);
                    }
            }
        for (int u = 0; u < W; u++) for (int v = 0; v < DB; v++) if (u == 0 || v == 0 || u == W - 1 || v == DB - 1) g.set(u, roof + 1, v, white);
        for (int y = roof + 1; y <= roof + 6; y++) g.set(W / 2, y, DB / 2, y == roof + 1 ? band : ROD);   // the aerial
        g.doorX = 3;
        for (int i = 0; i < sections; i++) {
            int o = i * S;
            g.door(o + 3, 0, 0, 0, 1, "birch");
            g.set(o + 3, 2, 0, PANE);
            CityGrand.scissor(g, o + 1, o + 2, o + 3, 2, 0, H, K - 1);
            for (int k = 0; k < K; k++) {
                int l = k * H;
                for (int v = 1; v <= DB - 2; v++) for (int y = l; y <= l + H - 2; y++) if (g.get(o + 4, y, v) == null) g.set(o + 4, y, v, white);
                g.door(o + 4, l, 5, 1, 1, "birch");
                // the balcony door at the back, the balcony (a top slab, rails round it); on the ground, the terrace
                g.door(o + 7, l, DB - 1, 2, 1, "birch");
                if (k > 0) {
                    for (int u = o + 5; u <= o + 9; u++) { g.set(u, l - 1, DB, "minecraft:smooth_stone_slab[type=top,waterlogged=false]"); g.set(u, l, DB + 1, "minecraft:iron_bars"); }
                    g.set(o + 4, l, DB, "minecraft:iron_bars");
                    g.set(o + 10, l, DB, "minecraft:iron_bars");
                    g.set(o + 4, l, DB + 1, "minecraft:iron_bars");
                    g.set(o + 10, l, DB + 1, "minecraft:iron_bars");
                }
                String bed = new String[]{"light_blue", "white", "orange", "lime"}[(i + k) % 4];
                g.put(o + 9, l, DB - 3, "minecraft:" + bed + "_bed[facing=south,occupied=false,part=foot]");
                g.put(o + 9, l, DB - 2, "minecraft:" + bed + "_bed[facing=south,occupied=false,part=head]");
                g.put(o + 9, l, 1, "minecraft:smoker[facing=west,lit=false]");
                g.put(o + 8, l, 1, "minecraft:barrel[facing=up,open=false]");
                g.put(o + 6, l, 4, "minecraft:crafting_table");
                g.put(o + 5, l, DB - 2, "minecraft:bookshelf");
                g.put(o + 9, l, 4, k % 2 == 0 ? "minecraft:potted_cactus" : "minecraft:potted_fern");
                g.put(o + 5, l, 1, "minecraft:note_block[instrument=harp,note=0,powered=false]");
                CityGrand.lamp(g, o + 7, l + H - 2, 3);
                CityGrand.lamp(g, o + 7, l + H - 2, 7);
                CityGrand.lamp(g, o + 3, l + H - 2, 8);
                CityGrand.lamp(g, o + 1, l + H - 2, 8);
            }
        }
        return g;
    }

    // ------------------------------------------------------------------ the grain elevator

    static CityGrand.Design elevator() {
        return elevator(10);
    }

    /** The grain up to {@code grain} in the silos (v49 10; from v50 2: a third full stood as solid as a hill once its cap was blown). */
    static CityGrand.Design elevator(int grain) {
        int W = 30, D = 22, H = 5, WH = 10, LV = 9, GRAIN = grain;       // the work house WH x WH at the front left, LV levels
        CityGrand.Design g = new CityGrand.Design(W, D);
        String con = "minecraft:light_gray_concrete", dark = "minecraft:gray_concrete", floor = "minecraft:smooth_stone";
        int top = LV * H - 1;                                            // 44: the work house's roof
        // the silos: three by three cylinders, walls of concrete, a third full of grain, capped at 29; a lamp hung in each from its
        // cap (11-17 blast bench: silos full to the cap stood as solid as a hill - the repair judged their tops ground, not a building's)
        double[] cu = {13.5, 19.5, 25.5}, cv = {4.5, 10.5, 16.5};
        boolean[][] silo = new boolean[W][D];
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++)
                for (double a : cu) for (double b : cv) if ((u + 0.5 - a) * (u + 0.5 - a) + (v + 0.5 - b) * (v + 0.5 - b) <= 3.2 * 3.2) silo[u][v] = true;
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (!silo[u][v]) { g.set(u, -1, v, (CityGrand.mix(0x510L, u, v) & 3) == 0 ? "minecraft:cobblestone" : "minecraft:andesite"); continue; }   // the yard (the work house's floor over it)
                boolean shell = !(u > 0 && silo[u - 1][v] && u < W - 1 && silo[u + 1][v] && v > 0 && silo[u][v - 1] && v < D - 1 && silo[u][v + 1]);
                g.set(u, -1, v, con);
                for (int y = 0; y <= 28; y++) g.set(u, y, v, shell ? (y % 6 == 5 ? dark : con) : y <= GRAIN ? "minecraft:hay_block[axis=y]" : AIR);
                g.set(u, 29, v, con);
            }
        for (double a : cu)
            for (double b : cv) {
                int lu = (int) Math.floor(a), lv = (int) Math.floor(b);
                for (int y = 21; y <= 28; y++) g.set(lu, y, lv, "minecraft:chain[axis=y,waterlogged=false]");
                g.set(lu, 20, lv, HANG);
            }
        // the work house: walls, small windows on a grid, floors every 5
        for (int u = 0; u < WH; u++)
            for (int v = 0; v < WH; v++) {
                boolean edge = u == 0 || v == 0 || u == WH - 1 || v == WH - 1;
                g.set(u, -1, v, edge ? dark : floor);
                for (int k = 1; k <= LV; k++) g.set(u, k * H - 1, v, edge ? dark : floor);
                if (!edge) continue;
                int a = v == 0 || v == WH - 1 ? u : v;
                boolean corner = (u == 0 || u == WH - 1) && (v == 0 || v == WH - 1);
                for (int y = 0; y < top; y++) {
                    int dy = y % H;
                    g.set(u, y, v, !corner && a % 3 == 1 && (dy == 1 || dy == 2) ? PANE : dy == H - 1 ? dark : con);
                }
                g.set(u, top + 1, v, con);
            }
        // the gallery over the silos, from the work house's level 30
        int gy = 30;
        for (int u = WH; u < W; u++)
            for (int v = 4; v <= 7; v++) {
                boolean edge = v == 4 || v == 7 || u == W - 1;
                g.set(u, gy - 1, v, con);
                for (int y = gy; y <= gy + 2; y++) g.set(u, y, v, edge ? (y == gy + 1 && u % 3 == 0 && u < W - 1 ? PANE : con) : AIR);
                g.set(u, gy + 3, v, dark);
            }
        for (int v = 5; v <= 6; v++) for (int y = gy; y <= gy + 1; y++) g.set(WH - 1, y, v, AIR);   // its way in from the work house
        for (int u = WH + 3; u < W - 1; u += 5) g.set(u, gy + 2, 5, HANG);
        g.door(13, gy, 7, 2, 1, "spruce");                              // out onto the silos' tops, either side (their hatches)
        g.door(19, gy, 4, 0, 1, "spruce");
        // the door, the stair to the top level
        g.doorX = 5;
        g.door(5, 0, 0, 0, 1, "spruce");
        CityGrand.scissor(g, 1, 2, 3, 1, 0, H, LV - 1);
        // each level: the machines (grindstones, hoppers), sacks, chains from the ceiling, lamps
        String[] mach = {"minecraft:grindstone[face=floor,facing=north]", "minecraft:hopper[enabled=true,facing=down]", "minecraft:barrel[facing=up,open=false]", "minecraft:composter[level=0]"};
        for (int k = 0; k < LV; k++) {
            int l = k * H;
            for (int u = 5; u <= 8; u++)
                for (int v = 2; v <= 7; v++) {
                    if ((u + v + k) % 3 == 0) g.put(u, l, v, mach[(int) Math.floorMod(CityGrand.mix(0xE1EL + k, u, v), mach.length)]);
                    else if (v == 4 && u == 7) g.put(u, l + H - 2, v, "minecraft:chain[axis=y,waterlogged=false]");
                }
            CityGrand.lamp(g, 6, l + H - 2, 2);
            CityGrand.lamp(g, 6, l + H - 2, 7);
            CityGrand.lamp(g, 4, l + H - 2, 8);
        }
        return g;
    }

    // ------------------------------------------------------------------ the Orthodox cathedral

    static CityGrand.Design sobor() {
        return sobor(false);
    }

    /** {@code vault}: the great onion a shell over the air within. */
    static CityGrand.Design sobor(boolean vault) {
        int W = 22, D = 25, H = 4;
        CityGrand.Design g = new CityGrand.Design(W, D);
        String brick = "minecraft:bricks", white = "minecraft:calcite", gold = "minecraft:gold_block", blue = "minecraft:blue_concrete", floor = "minecraft:polished_andesite";
        int t0 = 8, t1 = 13, tD = 8;                                     // the bell tower: u 8..13, v 0..7
        int n0 = 4, n1 = 17, nv0 = 8, nv1 = 10;                         // the narthex: u 4..17, v 8..10
        int c0 = 2, c1 = 19, cv0 = 11, cv1 = 20;                        // the nave: u 2..19, v 11..20; the apse beyond
        double ax = 11, av = 21;
        CityGrand.Plan apse = (u, v) -> v >= cv1 + 1 && (u + 0.5 - ax) * (u + 0.5 - ax) + (v + 0.5 - av) * (v + 0.5 - av) <= 4.3 * 4.3;
        CityGrand.Plan nave = (u, v) -> u >= c0 && u <= c1 && v >= cv0 && v <= cv1 || apse.in(u, v);
        CityGrand.Plan narthex = (u, v) -> u >= n0 && u <= n1 && v >= nv0 && v <= nv1;
        CityGrand.Plan tower = (u, v) -> u >= t0 && u <= t1 && v >= 0 && v < tD;
        CityGrand.Plan all = (u, v) -> nave.in(u, v) || narthex.in(u, v) || tower.in(u, v);
        int naveTop = 12, nartTop = 8, belfry = 12, tTop = 15;          // roof slabs: the nave's at 12, the narthex's at 8, the tower's at 15
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (!all.in(u, v)) { g.set(u, -1, v, "minecraft:smooth_stone"); continue; }
                g.set(u, -1, v, (u + v) % 2 == 0 ? floor : "minecraft:polished_diorite");
                int part = tower.in(u, v) ? 0 : narthex.in(u, v) ? 1 : 2, o = CityGrand.out(all, u, v);
                int topY = part == 0 ? tTop : part == 1 ? nartTop : naveTop;
                // the outer walls, the tower's back wall over the narthex, the nave's front wall over it
                boolean wallHere = o >= 0 || part == 0 && v == tD - 1 || part == 2 && v == cv0 && u >= n0 && u <= n1;
                if (wallHere) {
                    boolean pil = CityGrand.outs(all, u, v) >= 2 || (o == 1 || o == 3) && v % 4 == 3 || (o == 0 || o == 2) && u % 4 == 3;
                    for (int y = 0; y < topY; y++) {
                        String s0 = pil || y == topY - 1 ? white : brick;
                        if (part == 2 && o >= 0 && !pil && y >= 3 && y <= 8 && ((o == 1 || o == 3) && v % 4 == 1 || apse.in(u, v))) s0 = y == 8 ? white : PANE;
                        if (part == 1 && o >= 0 && !pil && y >= 3 && y <= 5 && (u == n0 || u == n1)) s0 = PANE;
                        if (part == 0 && (u == 10 || u == 11) && v == 0 && y >= 5 && y <= 6) s0 = PANE;
                        if (part == 0 && y >= belfry + 1 && y <= belfry + 2 && ((v == 0 || v == tD - 1) && (u == 10 || u == 11) || (u == t0 || u == t1) && v >= 3 && v <= 4)) s0 = AIR;   // the belfry's arches
                        g.set(u, y, v, s0);
                    }
                    if (o >= 0 && part != 0) g.set(u, topY + 1, v, pil ? white : "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
                }
                if (part == 0) for (int k = 1; k <= 3; k++) g.set(u, k * H - 1, v, wallHere ? white : "minecraft:spruce_planks");
                g.set(u, topY, v, white);
            }
        // the ways through: the tower into the narthex, the narthex into the nave through its front wall (open arches; 11-17 in the
        // container's game the nave was walled off from the narthex: the arch had been cut in the narthex's open back row)
        for (int y = 0; y <= 2; y++) for (int u = 11; u <= 12; u++) g.set(u, y, tD - 1, AIR);
        for (int y = 0; y <= 3; y++) for (int u = 9; u <= 12; u++) g.set(u, y, cv0, AIR);
        // the tower's stair to the belfry, its door from the street; the bell; the tent roof and its onion
        g.doorX = 11;
        g.door(11, 0, 0, 0, 1, "dark_oak");
        CityGrand.scissor(g, 9, 10, 11, 1, 0, H, 3);
        g.set(11, belfry + 2, 3, "minecraft:bell[attachment=ceiling,facing=north,powered=false]");
        CityGrand.lamp(g, 12, belfry + 2, 6);
        CityGrand.lamp(g, 12, H - 2, 3);
        CityGrand.lamp(g, 12, 2 * H - 2, 3);
        CityGrand.lamp(g, 12, 3 * H - 2, 3);
        int[][] tent = {{0, 2}, {1, 3}, {2, 4}};                       // the tent roof: rings in by one, {inset, courses}
        int ty = tTop + 1;
        for (int[] ring : tent)
            for (int c = 0; c < ring[1]; c++, ty++)
                for (int u = t0 + ring[0]; u <= t1 - ring[0]; u++)
                    for (int v = 1 + ring[0]; v <= 6 - ring[0]; v++) g.set(u, ty, v, "minecraft:waxed_oxidized_cut_copper");
        onion(g, 11, 4, ty, new double[]{1.2, 1.6, 1.5, 1.0, 0.5}, gold, null);
        // the nave: a drum over its middle (open below), the gilt onion; four blue onions round it; the crosses
        double dx = 11, dv = 15.5;
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                double r = Math.hypot(u + 0.5 - dx, v + 0.5 - dv);
                if (r > 4.3) continue;
                if (r < 3.3) g.set(u, naveTop, v, AIR);                         // the drum open to the nave
                for (int y = naveTop; y <= naveTop + 6; y++) g.set(u, y, v, r >= 3.3 ? (y >= naveTop + 2 && y <= naveTop + 4 && ((u + v) % 3 == 0) ? PANE : y == naveTop + 6 ? white : brick) : AIR);
            }
        onion(g, dx, dv, naveTop + 7, new double[]{3.6, 4.6, 5.2, 5.3, 5.0, 4.4, 3.5, 2.5, 1.6, 1.0, 0.6}, gold, null, vault);
        for (double[] c : new double[][]{{5, 12.5}, {17, 12.5}, {5, 18.5}, {17, 18.5}}) {
            for (int u = 0; u < W; u++) for (int v = 0; v < D; v++) if (Math.hypot(u + 0.5 - c[0], v + 0.5 - c[1]) <= 1.8) for (int y = naveTop + 1; y <= naveTop + 2; y++) g.set(u, y, v, brick);
            onion(g, c[0], c[1], naveTop + 3, new double[]{1.5, 2.2, 2.4, 2.1, 1.5, 0.9, 0.5}, blue, gold);
        }
        // inside: the iconostasis with its royal doors, the altar in the apse, candles, the chandelier from the drum, lamps
        int iv = cv1;
        for (int u = c0 + 1; u <= c1 - 1; u++)
            if (apse.in(u, iv + 1))
                for (int y = 0; y <= 6; y++) if (!(u >= 10 && u <= 11 && y <= 1)) g.set(u, y, iv, (u + y) % 3 == 0 ? "minecraft:yellow_glazed_terracotta[facing=north]" : gold);
        g.door(10, 0, iv, 2, 2, "dark_oak");
        g.put(10, 0, iv + 3, "minecraft:smooth_quartz");
        g.put(11, 0, iv + 3, "minecraft:smooth_quartz");
        g.set(10, 1, iv + 3, "minecraft:candle[candles=3,lit=true,waterlogged=false]");
        g.set(11, 1, iv + 3, "minecraft:candle[candles=3,lit=true,waterlogged=false]");
        // the candle stands (an andesite wall: 1.20.1 has no polished andesite wall, the game in the container knew it not)
        for (int u : new int[]{5, 16}) for (int v : new int[]{13, 17}) { g.put(u, 0, v, "minecraft:andesite_wall"); g.set(u, 1, v, "minecraft:candle[candles=4,lit=true,waterlogged=false]"); }
        for (int y = 3; y <= naveTop + 6; y++) g.set(11, y, 15, "minecraft:chain[axis=y,waterlogged=false]");
        g.set(11, 2, 15, HANG);
        for (int u : new int[]{4, 8, 14, 18}) for (int v : new int[]{12, 16, 19}) CityGrand.lamp(g, u, naveTop - 1, v);
        for (int u : new int[]{6, 11, 15}) CityGrand.lamp(g, u, nartTop - 1, 9);
        CityGrand.lamp(g, 11, naveTop - 1, 22);
        return g;
    }

    /** An onion dome on (cu, cv) from y0 up: a disc of each radius in turn, solid ({@code star}, if any, strewn over its skin); its
     *  gilt tip and an Orthodox cross on top. */
    static void onion(CityGrand.Design g, double cu, double cv, int y0, double[] radii, String skin, String star) {
        onion(g, cu, cv, y0, radii, skin, star, false);
    }

    /** As above; {@code hollow}: only its shell (a cell with air beside it, over it or under it within the dome), air within. */
    static void onion(CityGrand.Design g, double cu, double cv, int y0, double[] radii, String skin, String star, boolean hollow) {
        int y = y0, u = (int) Math.floor(cu), v = (int) Math.floor(cv);
        for (int i = 0; i < radii.length; i++) {
            double r = radii[i], below = i > 0 ? radii[i - 1] : -1, above = i + 1 < radii.length ? radii[i + 1] : -1;
            boolean any = false;
            for (int a = (int) Math.floor(cu - r - 1); a <= cu + r + 1; a++)
                for (int b = (int) Math.floor(cv - r - 1); b <= cv + r + 1; b++)
                    if (Math.hypot(a + 0.5 - cu, b + 0.5 - cv) <= r) {
                        any = true;
                        boolean shell = !hollow || Math.hypot(a + 0.5 - cu, b + 0.5 - cv) > r - 1 || Math.hypot(a + 0.5 - cu, b + 0.5 - cv) > below
                                || Math.hypot(a + 0.5 - cu, b + 0.5 - cv) > above;
                        g.set(a, y, b, !shell ? AIR : star != null && Math.floorMod(CityGrand.mix(0x57A2L + y, a, b), 6) == 0 ? star : skin);
                    }
            if (!any) g.set(u, y, v, skin);                                  // a course too thin for any cell: its middle one
            y++;
        }
        g.set(u, y, v, "minecraft:gold_block");
        for (int k = 1; k <= 4; k++) g.set(u, y + k, v, "minecraft:iron_bars");
        g.set(u - 1, y + 3, v, "minecraft:iron_bars");
        g.set(u + 1, y + 3, v, "minecraft:iron_bars");
    }
}
