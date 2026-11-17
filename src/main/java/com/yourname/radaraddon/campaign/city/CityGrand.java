package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * CITY-42 (user 11-16 "可能还需要你做几个百货商场之类的 类似于斯大林格勒战役"; docs/ai/research/2026-11-16-stalingrad-buildings.md): the
 * big buildings of a city fought over street by street, after those of Stalingrad in 1942 - made as templates of kinds of their
 * own, stamped on a lot as any house is (CityPlanner.grandFor places them before the houses, the department store on a street corner
 * of the main street):
 * <ul>
 * <li>{@link #UNIVERMAG}: the central department store (the Univermag on the Square of the Fallen Fighters, 1937-38): an L of a
 * front wing and a wing back along the side street, its corner on the crossing rounded and crowned by an open rotunda; four storeys
 * of 5 (shop windows under a sign band; the first and second floors behind giant pilasters; a cornice; the fourth with small
 * windows; a balustraded parapet), a basement under all of it (the store's stockrooms and joinery; in January 1943 a staff's
 * headquarters), two stairs (one from the basement to the roof); counters, cash desks and goods by floor. In two hands
 * (".left": the corner at u = 0; ".right": at u = w - 1) so the corner always meets the street the lot follows on;</li>
 * <li>{@link #DEPT}: a department store of the late 1920s (Mendelsohn's Schocken stores): five storeys of ribbon windows between
 * white bands, the front corners rounded, the top storey set back behind a terrace, its stair in a tower of glass at the back;</li>
 * <li>{@link #BLOCK}: a block of flats of the 1930s (the "Pavlov's House" of the regional union, 1938): four storeys of plastered
 * brick in three or four sections, each with its door to the street, its stair (from the basement the people sheltered in) and a
 * flat each side of it on every floor; a low hipped roof;</li>
 * <li>{@link #MILL}: a steam mill of red brick (Gerhardt's, 1903/1908): five tall storeys under a gable roof, bands of brick, a
 * stair at one end, millstones, sacks and bins on every floor; the boiler house and its chimney in the yard behind.</li>
 * </ul>
 * Every storey has its lamps (no mob spawns inside), every stair is a wooden one climbed flight by flight (the scissor stair of
 * CityTowers), every door has its way clear on both sides. Templates face north (the street at v = -1, u across the front); pure.
 */
public final class CityGrand {
    private CityGrand() {}

    public static final String UNIVERMAG = "univermag", DEPT = "dept", BLOCK = "block", MILL = "mill";
    public static final String[] KINDS = {UNIVERMAG, DEPT, BLOCK, MILL};
    static final String AIR = "minecraft:air", PANE = "minecraft:glass_pane", HANG = "minecraft:lantern[hanging=true,waterlogged=false]",
            LAMP = "minecraft:lantern[hanging=false,waterlogged=false]";
    /** The department store: its lot, the front wing's depth, the side wing's width, the corner's radius, the storey. */
    public static final int U_W = 32, U_D = 24, U_FRONT = 14, U_SIDE = 14, U_R = 7, U_H = 5;
    /** The rotunda's columns' distance from the round corner's centre (clear of the pavilions at the round's ends). */
    static final int ROTUNDA = 4;

    static List<CityTemplates.Template> templates(int first, ToIntFunction<String> palette) {
        List<CityTemplates.Template> out = new ArrayList<>();
        Design u = univermag();
        out.add(u.pack(first + out.size(), UNIVERMAG + ".left", UNIVERMAG, palette));
        out.add(u.mirror().pack(first + out.size(), UNIVERMAG + ".right", UNIVERMAG, palette));
        out.add(ribbon().pack(first + out.size(), DEPT + ".ribbon", DEPT, palette));
        out.add(pavlov(3).pack(first + out.size(), BLOCK + ".pavlov.3", BLOCK, palette));
        out.add(pavlov(2).pack(first + out.size(), BLOCK + ".pavlov.2", BLOCK, palette));
        out.add(mill().pack(first + out.size(), MILL + ".gerhardt", MILL, palette));
        return out;
    }

    /** A building in the making: its cells, the cells kept clear (stairs, landings, the ways to doors), its street door. */
    static final class Design {
        final CityTowers.Cells c = new CityTowers.Cells();
        final Set<Long> keep = new HashSet<>();
        final int w, d;
        /** The street door (its lower half at y = 0): across the front, and back from it (CITY-44: a door behind a portico). */
        int doorX, doorZ;

        Design(int w, int d) {
            this.w = w;
            this.d = d;
        }

        void set(int u, int y, int v, String s) {
            c.set(u, y, v, s);
        }

        String get(int u, int y, int v) {
            return c.get(u, y, v);
        }

        void keep(int u, int y, int v) {
            keep.add(CityTowers.Cells.key(u, y, v));
        }

        boolean kept(int u, int y, int v) {
            return keep.contains(CityTowers.Cells.key(u, y, v));
        }

        /** Furniture: only on a cell nothing stands on (open: nothing or air dug out) and nothing keeps clear. */
        boolean put(int u, int y, int v, String s) {
            String at = c.get(u, y, v);
            if (at != null && !at.equals(AIR) || kept(u, y, v)) return false;
            c.set(u, y, v, s);
            return true;
        }

        /** A door of two leaves (or one) in a wall: the cells either side of it kept clear two high, {@code out} its outward (0 front ..). */
        void door(int u, int y, int v, int out, int leaves, String wood) {
            boolean alongU = out == 0 || out == 2;
            String facing = alongU ? "south" : "east";
            for (int k = 0; k < leaves; k++) {
                int du = alongU ? u + k : u, dv = alongU ? v : v + k;
                String hinge = k == 0 ? "left" : "right";
                set(du, y, dv, "minecraft:" + wood + "_door[facing=" + facing + ",half=lower,hinge=" + hinge + ",open=false,powered=false]");
                set(du, y + 1, dv, "minecraft:" + wood + "_door[facing=" + facing + ",half=upper,hinge=" + hinge + ",open=false,powered=false]");
                for (int s = -2; s <= 2; s++) {
                    if (s == 0) continue;
                    for (int h = 0; h <= 1; h++) {
                        if (alongU) keep(du, y + h, dv + s); else keep(du + s, y + h, dv);
                    }
                }
            }
        }

        /** The same building in the other hand: u turned about the middle, east and west swapped. */
        Design mirror() {
            Design m = new Design(w, d);
            for (Map.Entry<Long, String> e : c.at.entrySet()) {
                long k = e.getKey();
                int u = (short) (k >> 32), y = (short) (k >> 16), v = (short) k;
                m.set(w - 1 - u, y, v, mirrorState(e.getValue()));
            }
            m.doorX = w - 1 - doorX - 1;                              // the left leaf of the double door, in the other hand
            m.doorZ = doorZ;
            return m;
        }

        CityTemplates.Template pack(int index, String name, String kind, ToIntFunction<String> palette) {
            List<Long> keys = new ArrayList<>(c.at.keySet());
            java.util.Collections.sort(keys);
            short[] cells = new short[keys.size() * 4];
            int i = 0;
            for (long k : keys) {
                cells[i++] = (short) (k >> 32); cells[i++] = (short) (k >> 16); cells[i++] = (short) k;
                cells[i++] = (short) palette.applyAsInt(c.at.get(k));
            }
            CityTemplates.Template t = new CityTemplates.Template(index, name, kind, false, w, d, c.top + 1, doorX, 0, doorZ, cells);
            t.core = d;
            return t;
        }
    }

    /** A block state in the other hand: east and west swapped (facing, connections), hinges and stair shapes left for right. */
    static String mirrorState(String s) {
        int b = s.indexOf('[');
        if (b < 0) return s;
        String[] props = s.substring(b + 1, s.length() - 1).split(",");
        StringBuilder out = new StringBuilder(s.substring(0, b)).append('[');
        for (int i = 0; i < props.length; i++) {
            String[] kv = props[i].split("=", 2);
            String k = kv[0], v = kv.length > 1 ? kv[1] : "";
            if (k.equals("east")) k = "west"; else if (k.equals("west")) k = "east";
            if (k.equals("facing") || k.equals("hinge") || k.equals("shape"))
                v = v.replace("east", "\u0001").replace("west", "east").replace("\u0001", "west")
                        .replace("left", "\u0002").replace("right", "left").replace("\u0002", "right");
            if (i > 0) out.append(',');
            out.append(k).append('=').append(v);
        }
        return out.append(']').toString();
    }

    static String flight(String dir) {
        return "minecraft:spruce_stairs[facing=" + dir + ",half=bottom,shape=straight,waterlogged=false]";
    }

    /**
     * A scissor stair (CityTowers'): flights f = 0 .. n-1, flight f from level l0 + f h - the even ones in column a going back (+v,
     * rows v0+1 .. v0+h), out at row v0+h+1; the odd ones in column b coming forward (v0+h .. v0+1), out at row v0 - the slab
     * over each flight opened. Both columns' rows v0 .. v0+h+1 and the walk beside them ({@code side}, rows v0-1 .. v0+h+2) kept
     * clear on every level from l0 to two over the last landing. Returns {column, row} where the last flight comes out.
     */
    static int[] scissor(Design g, int a, int b, int side, int v0, int l0, int h, int n) {
        for (int f = 0; f < n; f++) {
            int l = l0 + f * h;
            boolean even = f % 2 == 0;
            int col = even ? a : b;
            for (int s = 0; s < h; s++) {
                int v = even ? v0 + 1 + s : v0 + h - s;
                g.set(col, l + s, v, flight(even ? "south" : "north"));
                if (s < h - 1) g.set(col, l + h - 1, v, AIR);
            }
        }
        for (int y = l0; y <= l0 + n * h + 2; y++) {
            for (int v = v0; v <= v0 + h + 1; v++) { g.keep(a, y, v); g.keep(b, y, v); }
            for (int v = v0 - 1; v <= v0 + h + 2; v++) g.keep(side, y, v);
        }
        return n % 2 == 1 ? new int[]{a, v0 + h + 1} : new int[]{b, v0};
    }

    /** A hanging lamp under the slab at y + 1 over (u, v) when the slab is there and the cell free. */
    static void lamp(Design g, int u, int y, int v) {
        String over = g.get(u, y + 1, v);
        if (over != null && !over.endsWith(":air")) g.put(u, y, v, HANG);
    }

    static long mix(long h, int a, int b) {
        return CityYards.mix(h, a, b);
    }

    // ------------------------------------------------------------------ the department store on the square (Univermag)

    /** The department store's plan: the front wing, the side wing, the corner at (0, 0) rounded. */
    static boolean univermagIn(int u, int v) {
        if (u < 0 || v < 0 || u >= U_W || v >= U_D) return false;
        if (!(v < U_FRONT || u < U_SIDE)) return false;
        if (u < U_R && v < U_R) {
            double du = u + 0.5 - U_R, dv = v + 0.5 - U_R;
            return du * du + dv * dv <= U_R * U_R;
        }
        return true;
    }

    /** Which way an edge cell of a plan looks out: 0 front (-v), 1 right (+u), 2 back (+v), 3 left (-u); -1 inside; the first. */
    interface Plan { boolean in(int u, int v); }

    static int out(Plan p, int u, int v) {
        if (!p.in(u, v)) return -1;
        if (!p.in(u, v - 1)) return 0;
        if (!p.in(u + 1, v)) return 1;
        if (!p.in(u, v + 1)) return 2;
        if (!p.in(u - 1, v)) return 3;
        return -1;
    }

    static int outs(Plan p, int u, int v) {
        int n = 0;
        if (!p.in(u, v - 1)) n++;
        if (!p.in(u + 1, v)) n++;
        if (!p.in(u, v + 1)) n++;
        if (!p.in(u - 1, v)) n++;
        return n;
    }

    static Design univermag() {
        int W = U_W, D = U_D, H = U_H, R = U_R;
        Design g = new Design(W, D);
        Plan in = CityGrand::univermagIn;
        String wall = "minecraft:calcite", pil = "minecraft:smooth_sandstone", span = "minecraft:light_gray_terracotta", base = "minecraft:polished_andesite",
                sign = "minecraft:polished_blackstone", rail = "minecraft:sandstone_wall", stone = "minecraft:stone_bricks";
        int roof = 4 * H - 1;                                           // the roof slab (19); the storeys at 0, 5, 10, 15
        // the floors: the basement's (-6), the ground floor's chequer (-1), each storey's slab, the roof; the basement dug out
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (!in.in(u, v)) {
                    if (v < R && u < R) g.set(u, -1, v, "minecraft:polished_andesite");   // the corner's pavement
                    else if (v >= U_FRONT) g.set(u, -1, v, (mix(0x5EED, u, v) & 3) == 0 ? "minecraft:cobblestone" : "minecraft:andesite");   // the yard
                    continue;
                }
                g.set(u, -H - 1, v, "minecraft:polished_andesite");
                for (int y = -H; y <= -2; y++) g.set(u, y, v, AIR);
                g.set(u, -1, v, (u + v) % 2 == 0 ? "minecraft:polished_diorite" : "minecraft:polished_andesite");
                for (int k = 1; k <= 4; k++) g.set(u, k * H - 1, v, k == 4 ? "minecraft:smooth_stone" : "minecraft:polished_andesite");
            }
        // the walls by course
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                int o = out(in, u, v);
                if (o < 0) continue;
                boolean arc = u < R && v < R, corner = !arc && outs(in, u, v) >= 2, street = o == 0 || o == 3 || arc;
                int a;
                if (arc) a = (int) Math.round(Math.atan2(R - (v + 0.5), R - (u + 0.5)) * R);
                else a = o == 0 || o == 2 ? u : v;
                boolean pier = corner || a % 4 == 0;
                String pane = arc ? "minecraft:glass" : PANE;           // on the round corner a pane's neighbours are diagonal: whole glass
                for (int y = -H; y <= -2; y++) g.set(u, y, v, stone);
                g.set(u, -1, v, base);
                for (int y = 0; y <= 3; y++) g.set(u, y, v, pier ? pil : y == 0 ? base : street ? pane : (y == 1 ? wall : pane));
                g.set(u, 4, v, street ? sign : wall);
                for (int y = 5; y <= 14; y++) {
                    String s;
                    if (pier || y == 14) s = pil;
                    else if (y >= 6 && y <= 8 || y >= 11 && y <= 13) s = pane;
                    else s = span;
                    g.set(u, y, v, s);
                }
                for (int y = 15; y <= 18; y++) g.set(u, y, v, !corner && (a % 4 == 1 || a % 4 == 2) && (y == 16 || y == 17) ? pane : wall);
                g.set(u, roof, v, pil);
                g.set(u, roof + 1, v, pier ? pil : rail);
                if (o == 0 && !arc) {                                   // the front: a balcony ledge over the sign band, the cornices
                    g.set(u, 4, -1, "minecraft:smooth_sandstone_slab[type=top,waterlogged=false]");
                    g.set(u, 5, -1, rail);
                    g.set(u, 14, -1, "minecraft:smooth_sandstone_stairs[facing=south,half=top,shape=straight,waterlogged=false]");
                    g.set(u, roof, -1, "minecraft:smooth_sandstone_slab[type=top,waterlogged=false]");
                }
            }
        // the doors: two leaves in the middle of the front wing's front, glass over them; the yard's from the front wing's back
        int dx = (R + W - 1) / 2;
        g.doorX = dx;
        g.door(dx, 0, 0, 0, 2, "dark_oak");
        for (int y = 2; y <= 3; y++) { g.set(dx, y, 0, PANE); g.set(dx + 1, y, 0, PANE); }
        g.door(W - 10, 0, U_FRONT - 1, 2, 1, "spruce");
        // the stairs: from the basement to the roof in the side wing (by its outer wall), from the ground floor to the fourth at the
        // front wing's far end
        int[] top = scissor(g, 1, 2, 3, U_FRONT + 1, -H, H, 5);
        scissor(g, W - 3, W - 2, W - 4, 3, 0, H, 3);
        // the stair house on the roof over the first, its door onto the roof
        for (int u = 0; u <= 3; u++)
            for (int v = U_FRONT; v <= U_FRONT + H + 3; v++) {
                boolean edge = u == 0 || u == 3 || v == U_FRONT || v == U_FRONT + H + 3;
                for (int y = roof + 1; y <= roof + 3; y++) if (edge) g.set(u, y, v, wall); else if (g.get(u, y, v) == null) g.set(u, y, v, AIR);
                g.set(u, roof + 4, v, pil);
            }
        g.door(3, roof + 1, top[1], 1, 1, "spruce");
        g.set(2, roof + 3, U_FRONT + 4, HANG);
        // the rotunda over the corner: eight columns round (ROTUNDA from the round's centre), an entablature and a flat dome, a flag
        double ox = R, oz = R;
        for (int k = 0; k < 8; k++) {
            double t = k * Math.PI / 4;
            int cu = (int) Math.floor(ox + ROTUNDA * Math.cos(t)), cv = (int) Math.floor(oz + ROTUNDA * Math.sin(t));
            for (int y = roof + 1; y <= roof + 4; y++) g.set(cu, y, cv, "minecraft:quartz_pillar[axis=y]");
        }
        for (int u = 0; u < 2 * R; u++)
            for (int v = 0; v < 2 * R; v++) {
                double r = Math.hypot(u + 0.5 - ox, v + 0.5 - oz);
                if (r <= ROTUNDA + 0.7 && g.get(u, roof + 5, v) == null) g.set(u, roof + 5, v, r >= ROTUNDA - 0.7 ? pil : "minecraft:smooth_sandstone_slab[type=top,waterlogged=false]");
                if (r <= ROTUNDA - 1.6) g.set(u, roof + 6, v, "minecraft:smooth_sandstone_slab[type=bottom,waterlogged=false]");
            }
        for (int y = roof + 7; y <= roof + 12; y++) g.set(R, y, R, "minecraft:iron_bars");
        for (int y = roof + 10; y <= roof + 12; y++) for (int s = 1; s <= 3; s++) g.set(R + s, y, R, "minecraft:red_wool");
        g.set(R, roof + 5, R, pil);                                     // a whole block over the lamp: a top slab does not hold one up
        g.set(R, roof + 4, R, HANG);
        // the two pavilions where the round corner meets the straight fronts
        for (int[] p : new int[][]{{R, 0}, {0, R}})
            for (int u = p[0]; u <= p[0] + 2; u++)
                for (int v = p[1]; v <= p[1] + 2; v++) {
                    for (int y = roof + 1; y <= roof + 2; y++) g.set(u, y, v, pil);
                    g.set(u, roof + 3, v, "minecraft:smooth_sandstone_slab[type=bottom,waterlogged=false]");
                }
        // inside: columns on a grid of 6, the counters and the goods by floor, the basement's stores, the lamps
        String[][] goods = {
                {"minecraft:barrel[facing=up,open=false]", "minecraft:brewing_stand[has_bottle_0=false,has_bottle_1=false,has_bottle_2=false]", "minecraft:cake[bites=0]", "minecraft:lectern[facing=north,has_book=false,powered=false]", "minecraft:potted_azalea_bush"},
                {"minecraft:note_block[instrument=harp,note=0,powered=false]", "minecraft:jukebox[has_record=false]", "minecraft:red_wool", "minecraft:yellow_wool", "minecraft:lectern[facing=north,has_book=false,powered=false]"},
                {"minecraft:loom[facing=north]", "minecraft:white_wool", "minecraft:blue_wool", "minecraft:brown_wool", "minecraft:lectern[facing=north,has_book=false,powered=false]"},
                {"minecraft:bookshelf", "minecraft:cartography_table", "minecraft:chest[facing=south,type=single,waterlogged=false]", "minecraft:potted_fern", "minecraft:lectern[facing=north,has_book=false,powered=false]"},
        };
        String[] cellar = {"minecraft:barrel[facing=up,open=false]", "minecraft:chest[facing=south,type=single,waterlogged=false]", "minecraft:crafting_table",
                "minecraft:stonecutter[facing=north]", "minecraft:barrel[facing=up,open=false]", "minecraft:cartography_table"};
        for (int k = -1; k <= 3; k++) {
            int l = k * H;
            for (int u = 1; u < W - 1; u++)
                for (int v = 1; v < D - 1; v++) {
                    if (!in.in(u, v) || out(in, u, v) >= 0) continue;
                    if (u % 6 == 3 && v % 6 == 3) {                     // a column
                        for (int y = l; y <= l + H - 2; y++) if (!g.kept(u, y, v) && g.get(u, y, v) == null) g.set(u, y, v, k < 0 ? stone : "minecraft:polished_andesite");
                        continue;
                    }
                    if (u % 6 == 0 && v % 6 == 0) { lamp(g, u, l + H - 2, v); continue; }
                    boolean nearWall = out(in, u - 1, v) >= 0 || out(in, u + 1, v) >= 0 || out(in, u, v - 1) >= 0 || out(in, u, v + 1) >= 0;
                    if (k < 0) {                                        // the basement: stores along its walls
                        if (nearWall && (u + v) % 3 != 0) g.put(u, l, v, cellar[(int) Math.floorMod(mix(0xCE11A2L, u, v), cellar.length)]);
                        continue;
                    }
                    // the counters: rows across the floor every 6, a cash desk at each end, goods on the walls
                    if (v % 6 == 1 && u % 6 >= 1 && u % 6 <= 4 && !nearWall) g.put(u, l, v, (u % 6 == 1) ? goods[k][4] : "minecraft:dark_oak_slab[type=top,waterlogged=false]");
                    else if (nearWall && (u + v + k) % 4 == 0) g.put(u, l, v, goods[k][(int) Math.floorMod(mix(0x6000D5L + k, u, v), 4)]);
                }
        }
        return g;
    }

    // ------------------------------------------------------------------ the department store of ribbon windows (Schocken)

    static Design ribbon() {
        int W = 26, D = 16, H = 4, R = 3;
        Design g = new Design(W, D);
        Plan in = (u, v) -> {
            if (u < 0 || v < 0 || u >= W || v >= D) return false;
            if (v < R && (u < R || u >= W - R)) {
                double du = (u < R ? u + 0.5 - R : u + 0.5 - (W - R)), dv = v + 0.5 - R;
                return du * du + dv * dv <= R * R;
            }
            return true;
        };
        Plan top = (u, v) -> in.in(u, v) && v >= 2;                    // the fifth storey set back from the front
        String white = "minecraft:white_concrete", lit = "minecraft:sea_lantern", grey = "minecraft:light_gray_concrete";
        int roof = 5 * H - 1;                                            // 19
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (!in.in(u, v)) { g.set(u, -1, v, "minecraft:polished_andesite"); continue; }
                g.set(u, -1, v, (u / 2 + v / 2) % 2 == 0 ? "minecraft:polished_diorite" : "minecraft:smooth_stone");
                for (int k = 1; k <= 4; k++) g.set(u, k * H - 1, v, "minecraft:smooth_stone");
                if (top.in(u, v)) g.set(u, roof, v, "minecraft:smooth_stone");
            }
        for (int k = 0; k < 5; k++) {
            Plan p = k == 4 ? top : in;
            int l = k * H;
            for (int u = 0; u < W; u++)
                for (int v = 0; v < D; v++) {
                    int o = out(p, u, v);
                    if (o < 0) continue;
                    boolean tower = u >= W - 5 && v >= D - 9;          // the stair's glass tower at the back
                    boolean round = v < R && (u < R || u >= W - R);
                    String glass = round ? "minecraft:glass" : PANE;
                    boolean front = o == 0 || round || (o == 1 || o == 3) && v < 6;
                    int a = o == 0 || o == 2 ? u : v;
                    for (int dy = 0; dy < H; dy++) {
                        int y = l + dy;
                        String s;
                        if (tower) s = dy == H - 1 ? white : "minecraft:glass";
                        else if (k == 0) s = dy == H - 1 ? (front && a % 5 == 2 ? lit : white) : front ? (a % 5 == 0 && !round ? white : glass) : (dy >= 1 && a % 2 == 1 ? glass : white);
                        else if (dy == 0) s = white;
                        else if (dy == H - 1) s = front && a % 5 == 2 && !round ? lit : white;
                        else s = front || a % 2 == 1 ? glass : white;
                        g.set(u, y, v, s);
                    }
                }
        }
        // the terrace before the set-back storey: its parapet; the roof's parapet
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (out(in, u, v) >= 0 && v < 2) g.set(u, 4 * H, v, white);
                if (out(top, u, v) >= 0 && !(u >= W - 5 && v >= D - 9)) g.set(u, roof + 1, v, grey);
            }
        // the doors: two leaves in the middle of the front
        int dx = W / 2 - 1;
        g.doorX = dx;
        g.door(dx, 0, 0, 0, 2, "dark_oak");
        g.set(dx, 2, 0, PANE); g.set(dx + 1, 2, 0, PANE);
        // the stair in the glass tower, to the roof; its house on the roof (glass), its door onto the roof
        int[] up = scissor(g, W - 3, W - 2, W - 4, D - 8, 0, H, 5);
        for (int u = W - 4; u <= W - 1; u++)
            for (int v = D - 9; v <= D - 1; v++) {
                boolean edge = u == W - 4 || u == W - 1 || v == D - 9 || v == D - 1;
                for (int y = roof + 1; y <= roof + 3; y++) if (edge) g.set(u, y, v, "minecraft:glass"); else if (g.get(u, y, v) == null) g.set(u, y, v, AIR);
                g.set(u, roof + 4, v, white);
            }
        g.door(W - 4, roof + 1, up[1], 3, 1, "spruce");
        g.set(W - 2, roof + 3, D - 5, HANG);
        // a flagpole on the set-back storey's roof, the store's name band on the terrace (a lit strip)
        for (int y = roof + 1; y <= roof + 7; y++) g.set(2, y, 4, "minecraft:iron_bars");
        for (int y = roof + 5; y <= roof + 7; y++) for (int s = 1; s <= 3; s++) g.set(2 + s, y, 4, "minecraft:red_wool");
        // inside: counters in rows, goods by the walls, lamps, columns
        String[] goods = {"minecraft:barrel[facing=up,open=false]", "minecraft:chest[facing=south,type=single,waterlogged=false]", "minecraft:loom[facing=north]", "minecraft:bookshelf",
                "minecraft:jukebox[has_record=false]", "minecraft:potted_bamboo", "minecraft:white_wool", "minecraft:light_blue_wool"};
        for (int k = 0; k < 5; k++) {
            int l = k * H;
            Plan p = k == 4 ? top : in;
            for (int u = 1; u < W - 1; u++)
                for (int v = 1; v < D - 1; v++) {
                    if (!p.in(u, v) || out(p, u, v) >= 0) continue;
                    if (u % 5 == 2 && v % 5 == 3) { for (int y = l; y <= l + H - 2; y++) if (!g.kept(u, y, v) && g.get(u, y, v) == null) g.set(u, y, v, grey); continue; }
                    if (u % 5 == 0 && v % 4 == 1) { lamp(g, u, l + H - 2, v); continue; }
                    boolean nearWall = out(p, u - 1, v) >= 0 || out(p, u + 1, v) >= 0 || out(p, u, v - 1) >= 0 || out(p, u, v + 1) >= 0;
                    if (v % 5 == 1 && u % 5 >= 1 && u % 5 <= 3 && !nearWall && v > 2) g.put(u, l, v, u % 5 == 1 ? "minecraft:lectern[facing=north,has_book=false,powered=false]" : "minecraft:smooth_quartz_slab[type=top,waterlogged=false]");
                    else if (nearWall && v > 2 && (u + v + k) % 3 == 0) g.put(u, l, v, goods[(int) Math.floorMod(mix(0xDE97L + k, u, v), goods.length)]);
                }
        }
        return g;
    }

    // ------------------------------------------------------------------ the block of flats (Pavlov's House)

    static final int B_SECTION = 10, B_D = 12, B_H = 4;

    static Design pavlov(int sections) {
        int S = B_SECTION, W = S * sections + 1, D = B_D, H = B_H;
        Design g = new Design(W, D);
        String wall = "minecraft:white_terracotta", brick = "minecraft:bricks", stone = "minecraft:stone_bricks", floor = "minecraft:spruce_planks";
        int roof = 4 * H - 1;                                           // 15
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                boolean edge = u == 0 || v == 0 || u == W - 1 || v == D - 1, party = u % S == 0;
                g.set(u, -H - 1, v, "minecraft:cobblestone");           // the basement's floor; its walls; dug out
                for (int y = -H; y <= -2; y++) g.set(u, y, v, edge ? stone : party && v % 3 == 0 ? stone : AIR);
                g.set(u, -1, v, edge ? brick : floor);
                for (int k = 1; k <= 4; k++) g.set(u, k * H - 1, v, edge ? wall : k == 4 ? "minecraft:smooth_stone" : floor);
                if (!edge && !party) continue;
                for (int k = 0; k < 4; k++)
                    for (int dy = 0; dy < H - 1; dy++) {
                        int y = k * H + dy, o = u % S;                  // o: the place within the section
                        String s = y == 0 ? brick : wall;
                        if (edge && (v == 0 || v == D - 1) && !party) {
                            boolean win = dy >= 1 && (o == 6 || o == 8 || o == 2 && v == 0 && k > 0 || o == 2 && v == D - 1);
                            if (win) s = PANE;
                        } else if (edge && (u == 0 || u == W - 1) && (v == 4 || v == 8) && dy >= 1) s = PANE;
                        if (s.equals(wall) && (mix(0xB21C4L, u * 31 + y, v) & 15) == 0) s = brick;   // the plaster off: brick showing
                        g.set(u, y, v, s);
                    }
            }
        // the low hipped roof: courses of slabs, a half block a course
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                int ring = Math.min(Math.min(u, W - 1 - u), Math.min(v, D - 1 - v));
                int y = roof + 1 + ring / 2;
                g.set(u, y, v, "minecraft:deepslate_tile_slab[type=" + (ring % 2 == 0 ? "bottom" : "top") + ",waterlogged=false]");
            }
        // the loft under it lit along the ridge (closed and dark, zombies spawned in it: TK-017 run 11-17)
        for (int u = 4; u < W - 2; u += 8) g.set(u, roof + 1, D / 2, LAMP);
        g.doorX = 3;
        for (int i = 0; i < sections; i++) {
            int o = i * S;
            // the section's door from the street into its stair hall; the stair from the basement to the fourth floor
            g.door(o + 3, 0, 0, 0, 1, "spruce");
            g.set(o + 3, 2, 0, PANE);
            scissor(g, o + 1, o + 2, o + 3, 2, -H, H, 4);
            for (int k = 0; k < 4; k++) {
                int l = k * H;
                // the wall between the hall and the flat, its door; the flat's things
                for (int v = 1; v <= D - 2; v++) for (int y = l; y <= l + H - 2; y++) if (g.get(o + 4, y, v) == null) g.set(o + 4, y, v, wall);
                g.door(o + 4, l, 5, 1, 1, "spruce");
                String bed = new String[]{"white", "red", "blue", "green"}[(i + k) % 4];
                g.put(o + 8, l, D - 3, "minecraft:" + bed + "_bed[facing=south,occupied=false,part=foot]");
                g.put(o + 8, l, D - 2, "minecraft:" + bed + "_bed[facing=south,occupied=false,part=head]");
                g.put(o + 9, l, 2, "minecraft:smoker[facing=west,lit=false]");
                g.put(o + 9, l, 3, "minecraft:cauldron");
                g.put(o + 9, l, 1, "minecraft:barrel[facing=up,open=false]");
                g.put(o + 7, l, 6, "minecraft:crafting_table");
                g.put(o + 5, l, D - 2, "minecraft:chest[facing=east,type=single,waterlogged=false]");
                g.put(o + 9, l, 6, "minecraft:bookshelf");
                g.put(o + 9, l, 7, (k % 2 == 0) ? "minecraft:potted_poppy" : "minecraft:potted_fern");
                g.put(o + 6, l, D - 2, "minecraft:spruce_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]");
                lamp(g, o + 7, l + H - 2, 3);
                lamp(g, o + 7, l + H - 2, 8);
                lamp(g, o + 3, l + H - 2, 9);
                lamp(g, o + 1, l + H - 2, 10);
            }
            // the basement: the shelter's benches and stores, lamps
            int l = -H;
            g.put(o + 6, l, 2, "minecraft:barrel[facing=up,open=false]");
            g.put(o + 7, l, 2, "minecraft:chest[facing=south,type=single,waterlogged=false]");
            for (int u = o + 5; u <= o + 8; u++) g.put(u, l, D - 2, "minecraft:spruce_slab[type=top,waterlogged=false]");
            lamp(g, o + 7, l + H - 2, 6);
            lamp(g, o + 3, l + H - 2, 10);
            lamp(g, o + 9, l + H - 2, 4);
        }
        return g;
    }

    // ------------------------------------------------------------------ the steam mill (Gerhardt's)

    static final int M_W = 30, M_DEPTH = 14, M_D = 22, M_H = 5;

    static Design mill() {
        int W = M_W, DM = M_DEPTH, D = M_D, H = M_H;
        Design g = new Design(W, D);
        String brick = "minecraft:bricks", white = "minecraft:white_terracotta", floor = "minecraft:spruce_planks", post = "minecraft:polished_basalt[axis=y]";
        int roof = 5 * H - 1;                                           // 24
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                if (v >= DM) { g.set(u, -1, v, (mix(0x3A11L, u, v) & 3) == 0 ? "minecraft:cobblestone" : "minecraft:andesite"); continue; }
                boolean edge = u == 0 || v == 0 || u == W - 1 || v == DM - 1;
                g.set(u, -1, v, edge ? "minecraft:stone_bricks" : "minecraft:smooth_stone");
                for (int k = 1; k <= 5; k++) g.set(u, k * H - 1, v, edge ? brick : floor);
                if (!edge) continue;
                int a = v == 0 || v == DM - 1 ? u : v;
                boolean corner = (u == 0 || u == W - 1) && (v == 0 || v == DM - 1);
                for (int k = 0; k < 5; k++)
                    for (int dy = 0; dy < H - 1; dy++) {
                        int y = k * H + dy;
                        String s = !corner && dy >= 1 && (a % 4 == 1 || a % 4 == 2) ? PANE : brick;
                        if (s.equals(brick) && (mix(0x9E9A9DL, u * 17 + y, v) & 31) == 0) s = white;   // the whitewash left in patches
                        g.set(u, y, v, s);
                    }
                if (v == 0) {                                           // the bands and the corbelled cornice over the street
                    g.set(u, 9, -1, "minecraft:brick_slab[type=top,waterlogged=false]");
                    g.set(u, 19, -1, "minecraft:brick_slab[type=top,waterlogged=false]");
                    g.set(u, roof - 1, -1, "minecraft:brick_stairs[facing=south,half=top,shape=straight,waterlogged=false]");
                }
            }
        // the gable roof (CityYards': the town's tiles, the ridge along the front, the gables walled), the name across the gables
        CityYards.roofAlongU(g::set, W, DM, roof, "north", "south");
        for (int u = 4; u < W - 2; u += 8) g.set(u, roof + 1, DM / 2, LAMP);   // the loft lit along the ridge (as the block's)
        for (int v = 4; v <= DM - 5; v++) { g.set(0, roof + 3, v, white); g.set(W - 1, roof + 3, v, white); }
        // the doors: the loading door of two leaves in the middle of the front, the yard's behind
        int dx = W / 2 - 1;
        g.doorX = dx;
        g.door(dx, 0, 0, 0, 2, "spruce");
        for (int y = 2; y <= 3; y++) { g.set(dx, y, 0, brick); g.set(dx + 1, y, 0, brick); }
        g.door(dx, 0, DM - 1, 2, 1, "spruce");
        // the stair at the west end, from the ground floor to the fifth
        scissor(g, 1, 2, 3, 3, 0, H, 4);
        // inside: the posts, the machines down the middle, sacks and bins by the walls, chains from the ceilings, lamps
        String[] machine = {"minecraft:grindstone[face=floor,facing=north]", "minecraft:stonecutter[facing=north]", "minecraft:composter[level=0]", "minecraft:barrel[facing=up,open=false]"};
        for (int k = 0; k < 5; k++) {
            int l = k * H;
            for (int u = 1; u < W - 1; u++)
                for (int v = 1; v < DM - 1; v++) {
                    if (u % 6 == 3 && v % 5 == 2) { for (int y = l; y <= l + H - 2; y++) if (!g.kept(u, y, v) && g.get(u, y, v) == null) g.set(u, y, v, post); continue; }
                    if (u % 6 == 0 && (v == 4 || v == DM - 5)) { lamp(g, u, l + H - 2, v); continue; }
                    if ((v == 6 || v == 7) && u % 3 != 0 && u > 5) g.put(u, l, v, machine[(int) Math.floorMod(mix(0x3111L + k, u, v), machine.length)]);
                    else if ((v == 1 || v == DM - 2) && u > 5 && (u + k) % 3 != 0) g.put(u, l, v, (u + v + k) % 2 == 0 ? "minecraft:hay_block[axis=y]" : "minecraft:barrel[facing=up,open=false]");
                    else if ((v == 6 || v == 7) && u % 3 == 0 && u > 5) g.put(u, l + H - 2, v, "minecraft:chain[axis=y,waterlogged=false]");
                }
        }
        // the boiler house in the yard behind, its chimney
        int b0 = W - 14, b1 = W - 3, c0 = DM + 1, c1 = D - 2;
        for (int u = b0; u <= b1; u++)
            for (int v = c0; v <= c1; v++) {
                boolean edge = u == b0 || u == b1 || v == c0 || v == c1;
                g.set(u, -1, v, "minecraft:stone_bricks");
                for (int y = 0; y <= 4; y++) g.set(u, y, v, edge ? (y >= 1 && y <= 2 && !edge2(u, v, b0, b1, c0, c1) && (u + v) % 3 == 0 ? PANE : brick) : AIR);
                g.set(u, 5, v, "minecraft:smooth_stone");
            }
        g.door(b0 + 4, 0, c0, 0, 1, "spruce");
        g.put(b0 + 2, 0, c0 + 2, "minecraft:blast_furnace[facing=north,lit=false]");
        g.put(b0 + 3, 0, c0 + 2, "minecraft:blast_furnace[facing=north,lit=false]");
        g.put(b0 + 6, 0, c1 - 1, "minecraft:coal_block");
        g.put(b0 + 7, 0, c1 - 1, "minecraft:coal_block");
        g.put(b0 + 8, 0, c0 + 1, "minecraft:cauldron");
        lamp(g, b0 + 4, 3, c0 + 2);
        lamp(g, b0 + 8, 3, c0 + 3);
        for (int u = b1 - 3; u <= b1 - 1; u++)
            for (int v = c0 + 1; v <= c0 + 3; v++)
                for (int y = 0; y <= 40; y++) g.set(u, y, v, brick);
        return g;
    }

    private static boolean edge2(int u, int v, int b0, int b1, int c0, int c1) {
        return (u == b0 || u == b1) && (v == c0 || v == c1);
    }
}
