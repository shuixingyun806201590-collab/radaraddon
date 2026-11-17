package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * CITY-45 (user 11-17 "234做了吧", item 4: buildings broken as Stalingrad's were): ruins made from the big buildings' designs - kind
 * {@link #RUIN}, named "ruin." and the building's name, for the capital alone (CityPlanner.grandFor from v50):
 * <ul>
 * <li>{@code ruin.mill.gerhardt}: Gerhardt's mill as it still stands in Volgograd - its roof and gables gone, the top of its walls
 * broken off, shell holes through them, its floors fallen in places, the glass out, the brick blackened round the openings, rubble
 * on the floors under the holes;</li>
 * <li>{@code ruin.block.pavlov.3}: the block of flats with its east section fallen in - down to its first floor, a heap of rubble on
 * that, stubs of its front and back walls standing by the party wall - and the rest holed, burnt and its roof half gone.</li>
 * </ul>
 * What is kept: every cell the design keeps clear (stairs, landings, the ways to the doors), the doors and the flights themselves and
 * what they stand on (a ruin's stairs are still climbed flight by flight, its doors still passed: CityInteriorChecks' audit), and
 * all below the ground (the basements). The fallen section's own flights go with it whole. Lamps where the ruin is still dark under
 * a floor come from CityLights' patch, as any house's. Deterministic (its seed), pure.
 */
public final class CityRuins {
    private CityRuins() {}

    public static final String RUIN = "ruin";
    static final String AIR = CityGrand.AIR;
    static final String[] RUBBLE = {"minecraft:cobblestone", "minecraft:andesite", "minecraft:cracked_stone_bricks", "minecraft:bricks", "minecraft:mossy_cobblestone"};   // no gravel: a heap's floor may fall in under it
    static final String[] RUBBLE_SLAB = {"minecraft:cobblestone_slab[type=bottom,waterlogged=false]", "minecraft:andesite_slab[type=bottom,waterlogged=false]",
            "minecraft:brick_slab[type=bottom,waterlogged=false]", "minecraft:stone_brick_slab[type=bottom,waterlogged=false]"};
    static final String SOOT = "minecraft:blackstone", SOOT2 = "minecraft:cracked_polished_blackstone_bricks";

    static List<CityTemplates.Template> templates(int first, ToIntFunction<String> palette) {
        List<CityTemplates.Template> out = new ArrayList<>();
        CityGrand.Design mill = mill(CityGrand.mill(), 0x6E9A1L);
        out.add(mill.pack(first + out.size(), RUIN + "." + CityGrand.MILL + ".gerhardt", RUIN, palette));
        CityGrand.Design block = pavlov(CityGrand.pavlov(3), 0x9A71L);
        out.add(block.pack(first + out.size(), RUIN + "." + CityGrand.BLOCK + ".pavlov.3", RUIN, palette));
        return out;
    }

    /** The kind of building a ruin was ("mill" of "ruin.mill.gerhardt"); null for a name not a ruin's. */
    public static String was(String name) {
        if (!name.startsWith(RUIN + ".")) return null;
        int a = RUIN.length() + 1, b = name.indexOf('.', a);
        return b < 0 ? name.substring(a) : name.substring(a, b);
    }

    // ------------------------------------------------------------------ the cells a ruin keeps

    static boolean flight(String s) {
        return s != null && (s.contains("_door[") || s.contains("_stairs[") && s.contains("spruce") && s.contains("half=bottom") || s.contains("minecraft:ladder"));
    }

    /** Kept clear, a door or a flight, or what one of them stands on. */
    static boolean held(CityGrand.Design g, int u, int y, int v) {
        return y < 0 || g.kept(u, y, v) || flight(g.get(u, y, v)) || g.kept(u, y + 1, v) || flight(g.get(u, y + 1, v));
    }

    static boolean gone(CityGrand.Design g, int u, int y, int v) {
        String s = g.get(u, y, v);
        return s == null || s.equals(AIR);
    }

    static void knock(CityGrand.Design g, int u, int y, int v) {
        if (!held(g, u, y, v) && !gone(g, u, y, v)) g.set(u, y, v, AIR);
    }

    static double noise(long seed, int a, int b) {
        return (CityGrand.mix(seed, a, b) >>> 11) / (double) (1L << 53);
    }

    static List<long[]> cells(CityGrand.Design g) {
        List<long[]> out = new ArrayList<>();
        for (Map.Entry<Long, String> e : g.c.at.entrySet()) {
            long k = e.getKey();
            out.add(new long[]{(short) (k >> 32), (short) (k >> 16), (short) k});
        }
        out.sort((a, b) -> a[1] != b[1] ? Long.compare(a[1], b[1]) : a[2] != b[2] ? Long.compare(a[2], b[2]) : Long.compare(a[0], b[0]));
        return out;
    }

    // ------------------------------------------------------------------ the wounds

    /** Roof and gables gone from {@code from} up; the walls' tops broken off in steps of up to {@code jag}. */
    static void unroof(CityGrand.Design g, int from, int jag, long seed) {
        for (long[] c : cells(g)) {
            int u = (int) c[0], y = (int) c[1], v = (int) c[2];
            int cut = from - (int) (noise(seed, u / 2, v / 2 + 977) * (jag + 1));
            if (y >= cut) knock(g, u, y, v);
        }
    }

    /** Floors fallen in where the noise (in patches of 3) is under {@code p}: the floor, what stood on it; rubble on the floor below. */
    static void floors(CityGrand.Design g, int h, int storeys, double p, long seed) {
        for (int k = 1; k < storeys; k++) {
            int fy = k * h - 1;
            for (int u = 1; u < g.w - 1; u++)
                for (int v = 1; v < g.d - 1; v++) {
                    if (gone(g, u, fy, v) || noise(seed + k, u / 3, v / 3) >= p * (0.6 + 0.2 * k)) continue;
                    if (held(g, u, fy, v)) continue;
                    boolean wall = false;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (gone(g, u + d[0], fy, v + d[1]) && g.get(u + d[0], fy, v + d[1]) == null) wall = true;
                    if (wall) continue;                                  // the floor's edge in the outer wall stays
                    knock(g, u, fy, v);
                    for (int y = fy + 1; y < fy + h; y++) if (!g.kept(u, y, v) && !wallCell(g, u, y, v)) knock(g, u, y, v);
                    int below = fy - h + 1;                              // the floor under it: a slab or a block of rubble now and then
                    double r = noise(seed + 31 * k, u, v);
                    if (below >= 0 && gone(g, u, below, v) && !held(g, u, below, v) && r < 0.55)
                        g.set(u, below, v, r < 0.18 ? RUBBLE[(int) (r * 100) % 5] : RUBBLE_SLAB[(int) (r * 1000) % RUBBLE_SLAB.length]);
                }
        }
    }

    /** A cell of an outer wall (its outside side open past the design). */
    static boolean wallCell(CityGrand.Design g, int u, int y, int v) {
        return u == 0 || v == 0 || u == g.w - 1 || v == g.d - 1;
    }

    /** {@code n} shell holes through the walls between y 1 and {@code top}: balls of 1.2 to 2.5 knocked out. */
    static void holes(CityGrand.Design g, int n, int top, int depth, long seed) {
        for (int i = 0; i < n; i++) {
            double a = noise(seed, i, 1), b = noise(seed, i, 2), c = noise(seed, i, 3), r = 1.2 + 1.3 * noise(seed, i, 4);
            int side = (int) (a * 4), y = 1 + (int) (b * (top - 2)), u, v;
            switch (side) {
                case 0: u = (int) (c * g.w); v = 0; break;
                case 1: u = (int) (c * g.w); v = depth - 1; break;
                case 2: u = 0; v = (int) (c * depth); break;
                default: u = g.w - 1; v = (int) (c * depth);
            }
            int R = (int) Math.ceil(r);
            for (int du = -R; du <= R; du++)
                for (int dy = -R; dy <= R; dy++)
                    for (int dv = -R; dv <= R; dv++)
                        if (du * du + dy * dy + dv * dv <= r * r && v + dv >= 0) knock(g, u + du, y + dy, v + dv);
        }
    }

    /** The glass out (a pane in seven left); the walls round every opening blackened now and then. */
    static void burn(CityGrand.Design g, long seed) {
        for (long[] c : cells(g)) {
            int u = (int) c[0], y = (int) c[1], v = (int) c[2];
            String s = g.get(u, y, v);
            if (y < 0 || s == null) continue;
            if ((s.contains("glass") || s.contains("pane")) && noise(seed, u * 31 + y, v) < 0.86) { g.set(u, y, v, AIR); continue; }
        }
        for (long[] c : cells(g)) {
            int u = (int) c[0], y = (int) c[1], v = (int) c[2];
            String s = g.get(u, y, v);
            if (y < 0 || s == null || s.equals(AIR) || held(g, u, y, v) || !wallCell(g, u, y, v) || s.contains("_stairs") || s.contains("_slab") || s.contains("door")) continue;
            boolean byHole = false, overHole = AIR.equals(g.get(u, y - 1, v)) || AIR.equals(g.get(u, y - 2, v)) && !gone(g, u, y - 1, v);
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                String o = g.get(u + d[0], y + d[1], v + d[2]);
                if (o != null && o.equals(AIR) && !g.kept(u + d[0], y + d[1], v + d[2])) byHole = true;
            }
            double r = noise(seed + 7, u * 13 + y, v);
            if (overHole && r < 0.42) g.set(u, y, v, r < 0.3 ? SOOT : SOOT2);   // smoke rose out of the openings
            else if (byHole && r < 0.08) g.set(u, y, v, "minecraft:cobblestone");   // the face come off
        }
    }

    /** What stood indoors now under the open sky (furniture on a floor whose roof is gone) cleared, now and then a slab of rubble left. */
    static void strip(CityGrand.Design g, int h, long seed) {
        for (long[] c : cells(g)) {
            int u = (int) c[0], y = (int) c[1], v = (int) c[2];
            if (y < 0 || wallCell(g, u, y, v) || Math.floorMod(y, h) == h - 1 || gone(g, u, y, v) || held(g, u, y, v)) continue;
            boolean open = true;
            for (int k = y + 1; k <= g.c.top && open; k++) if (!gone(g, u, k, v)) open = false;
            if (!open) continue;
            double r = noise(seed, u * 7 + y, v);
            g.set(u, y, v, r < 0.25 && !gone(g, u, y - 1, v) ? RUBBLE_SLAB[(int) (r * 40) % RUBBLE_SLAB.length] : AIR);
        }
    }

    /** What hangs in the air with nothing round it taken away (twice: a block left alone by the first round goes in the second). */
    static void loose(CityGrand.Design g) {
        for (int pass = 0; pass < 2; pass++)
            for (long[] c : cells(g)) {
                int u = (int) c[0], y = (int) c[1], v = (int) c[2];
                if (y <= 0 || gone(g, u, y, v) || held(g, u, y, v)) continue;
                int n = 0;
                for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) if (!gone(g, u + d[0], y + d[1], v + d[2])) n++;
                if (n == 0) g.set(u, y, v, AIR);
            }
    }

    /** A heap of rubble round (cu, cv) on the ground of the lot (y 0 up), {@code r} across, {@code h} high at its middle; never in the street. */
    static void heap(CityGrand.Design g, double cu, double cv, double r, int h, int y0, long seed) {
        for (int u = (int) (cu - r - 1); u <= cu + r + 1; u++)
            for (int v = Math.max(0, (int) (cv - r - 1)); v <= cv + r + 1; v++) {
                double d = Math.hypot(u + 0.5 - cu, v + 0.5 - cv) / r;
                if (d > 1 || u < 0 || u >= g.w || v >= g.d) continue;
                double top = h * (1 - d * d) + noise(seed, u, v) * 1.2;
                int full = (int) Math.floor(top);
                for (int y = y0; y < y0 + full; y++) if (gone(g, u, y, v) && !held(g, u, y, v)) g.set(u, y, v, RUBBLE[(int) (noise(seed + y, u, v) * RUBBLE.length)]);
                if (top - full > 0.35 && gone(g, u, y0 + full, v) && !held(g, u, y0 + full, v))
                    g.set(u, y0 + full, v, RUBBLE_SLAB[(int) (noise(seed + 99, u, v) * RUBBLE_SLAB.length)]);
            }
    }

    // ------------------------------------------------------------------ the two ruins

    static CityGrand.Design copy(CityGrand.Design g) {
        CityGrand.Design m = new CityGrand.Design(g.w, g.d);
        for (Map.Entry<Long, String> e : g.c.at.entrySet()) { long k = e.getKey(); m.set((short) (k >> 32), (short) (k >> 16), (short) k, e.getValue()); }
        m.keep.addAll(g.keep);
        m.doorX = g.doorX;
        m.doorZ = g.doorZ;
        return m;
    }

    /** Gerhardt's mill: roofless, its top broken, holed, its floors fallen in, burnt; rubble at the foot of its back wall. */
    static CityGrand.Design mill(CityGrand.Design src, long seed) {
        CityGrand.Design g = copy(src);
        int h = CityGrand.M_H, top = 5 * h - 1, depth = CityGrand.M_DEPTH;
        unroof(g, top - 1, 6, seed);
        floors(g, h, 5, 0.62, seed + 1);
        holes(g, 14, top, depth, seed + 2);
        strip(g, h, seed + 6);
        burn(g, seed + 3);
        loose(g);
        heap(g, g.w * 0.3, depth + 1.5, 3.2, 2, 0, seed + 4);
        heap(g, g.w * 0.72, depth + 1.0, 2.6, 2, 0, seed + 5);
        return g;
    }

    /** The block of flats: its east section fallen in to a heap on its first floor, wall stubs by the party wall; the rest holed and burnt. */
    static CityGrand.Design pavlov(CityGrand.Design src, long seed) {
        CityGrand.Design g = copy(src);
        int s = CityGrand.B_SECTION, h = CityGrand.B_H, d = CityGrand.B_D, top = 4 * h - 1, e0 = 2 * s + 1;
        // the fallen section: its flights (above the ground) go whole, then everything over its first floor but the walls' stubs
        for (long[] c : cells(g)) {
            int u = (int) c[0], y = (int) c[1], v = (int) c[2];
            if (u >= e0 && y >= 0 && y < h && flight(g.get(u, y, v)) && !g.get(u, y, v).contains("door")) g.set(u, y, v, AIR);
            if (u < e0 || y < h) continue;
            boolean stub = (v == 0 || v == d - 1) && y <= top - (u - e0) * 3 + (int) (noise(seed, u, y / 2) * 2);
            if (!stub) g.set(u, y, v, AIR);
        }
        for (long[] c : cells(g)) {                                      // the flights' kept cells in the fallen part are free now
            int u = (int) c[0], y = (int) c[1], v = (int) c[2];
            if (u >= e0 && y >= 0) g.keep.remove(CityTowers.Cells.key(u, y, v));
        }
        heap(g, e0 + 4.5, d / 2.0, 6.2, 3, h, seed + 1);                // on the first floor's slab
        unroof(g, top, 3, seed + 2);
        floors(g, h, 4, 0.2, seed + 3);
        holes(g, 10, top, d, seed + 4);
        strip(g, h, seed + 6);
        burn(g, seed + 5);
        loose(g);
        return g;
    }
}
