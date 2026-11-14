package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * CITY-38 (user 11-13 "研究一下怎么做 ... 高层建筑 学习一定要全面"; docs/ai/research/2026-11-13-city-highrise-construction.md,
 * part A): the town's high buildings - office towers of 9 to 13 storeys after the Dutch and Belgian ones of 1920-1955 (the
 * Wolkenkrabber, the GEB tower, the Erasmushuis, the Boerentoren, the rebuilt Coolsingel) - made as templates of their own kind
 * ("tower"), stamped on a lot as any house is:
 * <ul>
 * <li>13 x 13 on the ground, storeys of 4 (A2 1), the ground floor a hall with shop windows either side of the door (A5 19);</li>
 * <li>four faces in one of four manners (A3): Art Deco stone (piers a block wide between pairs of windows, spandrels of terracotta,
 * A3 10), Nieuwe Bouwen (white bands and ribbon windows, A3 11), brick expressionism (narrow windows between brick piers, a stepped
 * crown, A3 12), the 1950s rebuilding (a concrete grid, brick under the windows, A3 13); a band every few storeys (A3 14);</li>
 * <li>a scissor stair in a core against one side wall, a flight a storey turning each way, up to a stair house on the roof (the
 * Wolkenkrabber's, A1), its door onto the roof terrace behind a parapet;</li>
 * <li>each storey an office floor: desks (lecterns), bookcases, cabinets (barrels), plants, lamps under the floor above (A7 26: the
 * floors furnished thin);</li>
 * <li>a crown by manner (A4): a copper-capped lantern, a lit band, brick merlons, a flagpole.</li>
 * </ul>
 * Templates face north (the street at v = -1, u across the front), as the exported ones do.
 */
final class CityTowers {
    private CityTowers() {}

    static final int W = 13, D = 13, STOREY = 4;
    static final int DECO = 0, NIEUWE = 1, BRICK = 2, POSTWAR = 3;
    static final String[] MANNERS = {"deco", "nieuwe", "brick", "postwar"};
    /** The core: its two flight columns against the west wall, its six rows. */
    static final int UA = 1, UB = 2, V0 = 5;

    /** The towers: every manner at 9 and 11 storeys, and two at 13 (the capital's tallest). */
    static List<CityTemplates.Template> templates(int first, ToIntFunction<String> palette) {
        List<CityTemplates.Template> out = new ArrayList<>();
        int[][] designs = {{DECO, 9}, {DECO, 13}, {NIEUWE, 9}, {NIEUWE, 11}, {BRICK, 9}, {BRICK, 11}, {POSTWAR, 11}, {POSTWAR, 13}};
        for (int[] dz : designs) out.add(build(first + out.size(), dz[0], dz[1], palette));
        return out;
    }

    static final class Cells {
        final Map<Long, String> at = new HashMap<>();
        int top;

        void set(int u, int y, int v, String st) {
            at.put(key(u, y, v), st);
            top = Math.max(top, y);
        }

        String get(int u, int y, int v) {
            return at.get(key(u, y, v));
        }

        static long key(int u, int y, int v) {
            return ((long) (u & 0xffff) << 32) | ((long) (y & 0xffff) << 16) | (v & 0xffff);
        }
    }

    static CityTemplates.Template build(int index, int manner, int storeys, ToIntFunction<String> palette) {
        Cells c = new Cells();
        String[] m = materials(manner);
        String wall = m[0], spandrel = m[1], base = m[2], trim = m[3], glass = m[4], floor = "minecraft:smooth_stone";
        int roof = storeys * STOREY - 1;                                  // the roof slab; the storeys stand on 0, 4, 8, ...
        // the floors: the ground floor's chequer over the lot, each storey's slab, the roof
        for (int u = 0; u < W; u++)
            for (int v = 0; v < D; v++) {
                c.set(u, -1, v, (u + v) % 2 == 0 ? "minecraft:polished_diorite" : "minecraft:polished_blackstone");
                for (int k = 1; k <= storeys; k++) {
                    int i = inset(manner, k - 1, storeys);              // the ceiling of storey k - 1: as wide as that storey
                    if (u <= W - 1 - i && v >= i && v <= D - 1 - i) c.set(u, k * STOREY - 1, v, floor);
                }
            }
        // the faces: walls round the lot, the windows by manner, the ground floor's shop windows and the door
        for (int k = 0; k < storeys; k++) {
            int l = k * STOREY, i = inset(manner, k, storeys), fw = W - i, fd = D - 2 * i;   // the storey's rectangle: u 0..W-1-i, v i..D-1-i
            if (i > 0 && inset(manner, k - 1, storeys) == 0)               // the terrace the set-back leaves, behind a parapet
                for (int u = 0; u < W; u++)
                    for (int v = 0; v < D; v++) if (u == W - 1 || v == 0 || v == D - 1) c.set(u, l, v, trim);
            for (int side = 0; side < 4; side++)
                for (int a = 0; a < (side % 2 == 0 ? fw : fd); a++) {
                    int n = side % 2 == 0 ? fw : fd;
                    int u = side == 0 ? a : side == 1 ? W - 1 - i : side == 2 ? W - 1 - i - a : 0, v = side == 0 ? i : side == 1 ? i + a : side == 2 ? D - 1 - i : D - 1 - i - a;
                    boolean corner = a == 0 || a == n - 1;
                    for (int dy = 0; dy < STOREY - 1; dy++) {
                        int y = l + dy;
                        String st;
                        if (corner) st = k == 0 ? base : wall;
                        else if (k == 0) st = dy == 0 && side != 0 ? base : side == 0 && (a <= 4 || a >= W - 5) && dy <= 2 ? glass : side == 0 && dy == 2 ? trim : dy == 0 ? base : (a % 3 == 0 ? base : glass);
                        else st = face(manner, k, storeys, a, dy, m);
                        c.set(u, y, v, st);
                    }
                    // the slab's edge on the face: a band in the manner's trim every few storeys, the spandrel else
                    if (!corner && k + 1 < storeys) c.set(u, l + STOREY - 1, v, (k + 1) % band(manner) == 0 ? trim : spandrel);
                }
        }
        // the street door, two high, in the middle of the front; the hall's glass either side of it
        int door = W / 2;
        c.set(door, 0, 0, "minecraft:dark_oak_door[facing=south,half=lower,hinge=left,open=false,powered=false]");
        c.set(door, 1, 0, "minecraft:dark_oak_door[facing=south,half=upper,hinge=left,open=false,powered=false]");
        c.set(door, 2, 0, trim);
        c.set(door - 1, 0, 0, base); c.set(door - 1, 1, 0, base); c.set(door + 1, 0, 0, base); c.set(door + 1, 1, 0, base);
        // the core: a scissor stair, storey k's flight in column UA going back (k even) or UB coming forward (k odd); the slab open
        // over each flight for headroom; the top flight up into the stair house on the roof
        for (int k = 0; k < storeys; k++) {
            int l = k * STOREY;
            boolean even = k % 2 == 0;
            int col = even ? UA : UB;
            for (int s = 0; s < STOREY; s++) {
                int v = even ? V0 + 1 + s : V0 + 4 - s;
                c.set(col, l + s, v, "minecraft:spruce_stairs[facing=" + (even ? "south" : "north") + ",half=bottom,shape=straight,waterlogged=false]");
                if (s < STOREY - 1) {
                    int hv = even ? V0 + 1 + s : V0 + 4 - s;
                    c.set(col, l + STOREY - 1, hv, "minecraft:air");      // the slab above open over this stair
                }
            }
            // the rail beside the flight on the open side (the other column is the other flight's): none needed, a wall behind
        }
        // the stair house: walls round the core's six rows and the column beside it, a roof over it, a door onto the terrace
        int top = storeys * STOREY;                                       // the roof terrace's standing level
        boolean lastEven = (storeys - 1) % 2 == 0;
        int arrive = lastEven ? V0 + 5 : V0;                              // where the top flight comes out
        for (int u = 0; u <= 3; u++)
            for (int v = V0 - 1; v <= V0 + 6; v++) {
                boolean edge = u == 0 || u == 3 || v == V0 - 1 || v == V0 + 6;
                for (int y = top; y <= top + 2; y++) if (edge) c.set(u, y, v, wall);
                c.set(u, top + 3, v, trim);
            }
        c.set(3, top, arrive, "minecraft:spruce_door[facing=west,half=lower,hinge=left,open=false,powered=false]");
        c.set(3, top + 1, arrive, "minecraft:spruce_door[facing=west,half=upper,hinge=left,open=false,powered=false]");
        c.set(3, top + 1, arrive == V0 ? V0 + 3 : V0 + 2, glass);
        c.set(2, top + 2, V0 + 2, "minecraft:lantern[hanging=true,waterlogged=false]");
        // the parapet round the roof terrace
        int ti = inset(manner, storeys - 1, storeys);
        for (int u = 0; u <= W - 1 - ti; u++)
            for (int v = ti; v <= D - 1 - ti; v++)
                if ((u == 0 || u == W - 1 - ti || v == ti || v == D - 1 - ti) && c.get(u, top, v) == null) c.set(u, top, v, trim);
        // the floors' furniture and lamps (not on the core, the column beside it or the way to it)
        for (int k = 0; k < storeys; k++) {
            int l = k * STOREY;
            int i = inset(manner, k, storeys);
            for (int u = 5; u <= W - 3 - i; u += 2) c.set(u, l, 3, "minecraft:lectern[facing=north,has_book=false,powered=false]");
            if (k > 0) for (int u = 5; u <= W - 2 - i; u++) c.set(u, l, D - 2 - i, (u + k) % 3 == 0 ? "minecraft:barrel[facing=up,open=false]" : "minecraft:bookshelf");
            c.set(W - 2 - i, l, 1 + i, "minecraft:potted_fern");
            c.set(W - 2 - i, l, D - 3 - i, k % 2 == 0 ? "minecraft:cartography_table" : "minecraft:potted_azalea_bush");
            for (int u : new int[]{5, 9}) for (int v : new int[]{2, 6, 9}) c.set(u, l + STOREY - 2, v, "minecraft:lantern[hanging=true,waterlogged=false]");
        }
        // the hall: a porter's desk, benches of slabs, plants by the door
        c.set(door + 2, 0, 3, "minecraft:barrel[facing=up,open=false]");
        c.set(door + 3, 0, 3, "minecraft:barrel[facing=up,open=false]");
        c.set(door - 2, 0, 1, "minecraft:potted_bamboo");
        c.set(door + 2, 0, 1, "minecraft:potted_bamboo");
        crown(c, manner, top, m);
        // the cells, as the exported templates hold them: x, y, z, palette index
        List<Long> keys = new ArrayList<>(c.at.keySet());
        short[] cells = new short[keys.size() * 4];
        int i = 0;
        for (long k : keys) {
            int u = (short) (k >> 32), y = (short) (k >> 16), v = (short) k;
            cells[i++] = (short) u; cells[i++] = (short) y; cells[i++] = (short) v; cells[i++] = (short) palette.applyAsInt(c.at.get(k));
        }
        String name = "tower." + MANNERS[manner] + "." + storeys + "f";
        CityTemplates.Template t = new CityTemplates.Template(index, name, "tower", false, W, D, c.top + 1, door, 0, 0, cells);
        t.core = D;
        return t;
    }

    /**
     * How far storey k of n stands back on its front, back and east (A2 4: the set-backs of the top; the stair core's west side goes
     * straight up): Art Deco and brick the top two storeys by 1, a terrace round them; the rest none.
     */
    static int inset(int manner, int k, int n) {
        return (manner == DECO || manner == BRICK) && k >= n - 2 && k >= 0 ? 1 : 0;
    }

    /** {wall, spandrel, base, trim, glass} of a manner (A8). */
    static String[] materials(int manner) {
        return switch (manner) {
            case DECO -> new String[]{"minecraft:smooth_sandstone", "minecraft:terracotta", "minecraft:polished_deepslate", "minecraft:cut_sandstone", "minecraft:glass_pane"};
            case NIEUWE -> new String[]{"minecraft:white_concrete", "minecraft:white_concrete", "minecraft:gray_concrete", "minecraft:light_gray_concrete", "minecraft:glass_pane"};
            case BRICK -> new String[]{"minecraft:bricks", "minecraft:mud_bricks", "minecraft:deepslate_bricks", "minecraft:brown_terracotta", "minecraft:glass_pane"};
            default -> new String[]{"minecraft:light_gray_concrete", "minecraft:bricks", "minecraft:polished_andesite", "minecraft:smooth_stone", "minecraft:gray_stained_glass_pane"};
        };
    }

    /** A band of the trim every this many storeys (A3 14). */
    static int band(int manner) {
        return manner == NIEUWE ? 1 : manner == BRICK ? 4 : 3;
    }

    /** A face's block at bay a (0 and W-1 the corners), dy over the storey's floor, storey k of n. */
    static String face(int manner, int k, int n, int a, int dy, String[] m) {
        boolean win = dy == 1 || dy == 2;
        return switch (manner) {
            case DECO -> a % 3 == 0 ? m[0] : win ? m[4] : m[1];                         // piers between pairs of windows
            case NIEUWE -> win ? m[4] : m[1];                                           // ribbon windows between white bands
            case BRICK -> a % 2 == 0 ? m[0] : win && k < n - 1 ? m[4] : win ? m[3] : m[0];   // narrow windows; the top storey's blind
            default -> a % 4 == 0 ? m[0] : win ? m[4] : m[1];                          // the concrete grid, brick under the windows
        };
    }

    /** The crown over the roof terrace (A4). */
    static void crown(Cells c, int manner, int top, String[] m) {
        int mid = W / 2;
        switch (manner) {
            case DECO -> {                                                             // a lantern of glass, a copper cap, a rod
                for (int u = mid - 1; u <= mid + 1; u++) for (int v = mid - 1; v <= mid + 1; v++) {
                    c.set(u, top, v, m[3]);
                    for (int y = top + 1; y <= top + 3; y++) c.set(u, y, v, (u == mid && v == mid) ? "minecraft:sea_lantern" : "minecraft:glass");
                    c.set(u, top + 4, v, "minecraft:waxed_weathered_cut_copper");
                }
                c.set(mid, top + 5, mid, "minecraft:waxed_weathered_cut_copper");
                for (int y = top + 6; y <= top + 8; y++) c.set(mid, y, mid, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]");
            }
            case NIEUWE -> {                                                           // a lit band on the parapet's front, a flag
                for (int u = 2; u <= W - 3; u++) c.set(u, top + 1, 0, "minecraft:ochre_froglight[axis=y]");
                flag(c, W - 2, top, D - 2);
            }
            case BRICK -> {                                                            // merlons on the parapet
                for (int u = 0; u <= W - 2; u++)
                    for (int v = 1; v <= D - 2; v++)
                        if ((u == 0 || u == W - 2 || v == 1 || v == D - 2) && (u + v) % 2 == 0 && c.get(u, top + 1, v) == null) c.set(u, top + 1, v, m[0]);
            }
            default -> {                                                               // a water tank on the roof, a flag
                for (int u = mid; u <= mid + 2; u++) for (int v = mid; v <= mid + 2; v++) {
                    c.set(u, top, v, "minecraft:iron_bars");
                    for (int y = top + 1; y <= top + 3; y++) c.set(u, y, v, "minecraft:iron_block");
                }
                flag(c, W - 2, top, 1);
            }
        }
    }

    static void flag(Cells c, int u, int top, int v) {
        for (int y = top; y <= top + 6; y++) c.set(u, y, v, "minecraft:iron_bars");
        String[] f = {"minecraft:red_wool", "minecraft:white_wool", "minecraft:blue_wool"};
        for (int k = 0; k < 3; k++) for (int s = 1; s <= 2; s++) c.set(u - s, top + 6 - k, v, f[k]);
    }
}
