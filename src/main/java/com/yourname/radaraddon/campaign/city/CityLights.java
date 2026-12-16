package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CITY-43 (user 11-17 "234做了吧", the survey in the container's real game: 83 of 195 templates had dark cells inside a zombie could
 * spawn on, 1748 in all; 89 had blocks that fall at the next update beside them - wall banners hung on air, dirt paths under a
 * block, factory lanterns hung from nothing, a fern on stone): a patch for each template, made once (deterministic, pure), stamped
 * over the template by CityPlanner from v50 (CityHouses.patch):
 * <ul>
 * <li>what would fall: a wall banner with nothing behind it turned round if there is a wall before it, else taken down; a dirt path
 * under a block made coarse dirt; a lantern hung from nothing given a chain up to the ceiling (none: stood on the floor, or taken
 * away); a standing lantern or torch with nothing under it hung or taken away; a plant off the soil taken away;</li>
 * <li>the dark: the block light worked out in the template's own frame (each light source its level, one less a step through a
 * cell light passes; slabs, stairs and leaves stop it - an under-estimate, so a lamp too many rather than one short), and every
 * cell a zombie could spawn on (its feet and head free, a full top under it, a roof over it) lit: a lantern hung under the ceiling
 * over it (a full block's or a bottom slab's underside, two clear over the floor) where one reaches the most dark cells, else a
 * lantern stood in a corner off the doors and stairs, else on the cell itself.</li>
 * </ul>
 * The templates themselves are not changed (a town of v49 and before is made again as it was).
 */
public final class CityLights {
    private CityLights() {}

    static final String HANG = "minecraft:lantern[hanging=true,waterlogged=false]", STAND = "minecraft:lantern[hanging=false,waterlogged=false]",
            CHAIN = "minecraft:chain[axis=y,waterlogged=false]", AIR = "minecraft:air";
    /** How far a lamp is looked for round a dark cell (columns, manhattan). */
    static final int REACH = 5;

    /** A template's patch: cells (u, y, v) and the state each takes. */
    public static final class Patch {
        public final List<int[]> at = new ArrayList<>();
        public final List<String> states = new ArrayList<>();
        public int lamps, standing, corner, torches, onCell, fixed, darkBefore, darkAfter, weakBefore, weakAfter;
    }

    private static final Map<Integer, Patch> CACHE = new ConcurrentHashMap<>();

    public static Patch patch(CityTemplates.Template t) {
        return CACHE.computeIfAbsent(t.index, k -> make(t));
    }

    // ------------------------------------------------------------------ what a block is

    static String id(String s) {
        if (s == null) return "minecraft:air";
        int b = s.indexOf('[');
        return b < 0 ? s : s.substring(0, b);
    }

    static boolean airish(String s) {
        return s == null || id(s).endsWith(":air");
    }

    private static final String[] PLANTS = {"grass", "fern", "dandelion", "poppy", "tulip", "orchid", "allium", "azure_bluet", "oxeye_daisy", "cornflower",
            "lily_of_the_valley", "sapling", "dead_bush", "tall_grass", "large_fern", "sunflower", "lilac", "rose_bush", "peony", "wither_rose", "sweet_berry_bush", "torchflower", "pink_petals"};

    static boolean plant(String s) {
        String n = id(s);
        if (n.contains("potted") || n.endsWith("grass_block") || n.contains("seagrass")) return false;
        for (String p : PLANTS) {
            int sep = n.length() - p.length() - 1;
            if (sep < 0 || !n.endsWith(p)) continue;
            char prefix = n.charAt(sep);
            if (prefix == ':' || prefix == '_' && !n.contains("block")) return true;
        }
        return false;
    }

    /** Nothing to bump into (a zombie stands in it). */
    static boolean passable(String s) {
        if (airish(s)) return true;
        String n = id(s);
        return n.contains("torch") || n.contains("banner") || n.endsWith("_sign") || n.contains("button") || n.contains("pressure_plate") || n.endsWith(":lever")
                || n.endsWith("redstone_wire") || n.endsWith(":tripwire") || n.endsWith("rail") || n.endsWith(":light") || n.endsWith(":vine") || n.endsWith("glow_lichen")
                || plant(s) || s.startsWith("minecraft:snow[layers=1");
    }

    /** Light goes through it (the rest stop it: full blocks, slabs, stairs, leaves, fluids). */
    static boolean lightPasses(String s) {
        if (passable(s)) return true;
        String n = id(s);
        return n.contains("glass") || n.endsWith("iron_bars") || n.contains("fence") || n.endsWith("_wall") || n.endsWith("_door") || n.contains("trapdoor") || n.contains("carpet")
                || n.contains("lantern") || n.endsWith(":chain") || n.endsWith("_bed") || n.contains("candle") || n.contains("flower_pot") || n.contains("potted") || n.endsWith(":ladder")
                || n.endsWith(":scaffolding") || n.endsWith(":cobweb") || n.endsWith("_rod") || n.endsWith("brewing_stand") || n.endsWith(":bell");
    }

    /** It keeps the sky off what is under it (glass, bars, fences, walls, chains, lamps, banners and leaves do not). */
    static boolean roof(String s) {
        if (passable(s)) return false;
        String n = id(s);
        return !(n.contains("glass") || n.endsWith("iron_bars") || n.contains("fence") || n.endsWith("_wall") || n.contains("lantern") || n.endsWith(":chain")
                || n.contains("leaves") || n.endsWith("_rod"));
    }

    static boolean slab(String s, String type) {
        return s != null && id(s).endsWith("_slab") && s.contains("type=" + type);
    }

    static boolean stairs(String s) {
        return s != null && id(s).endsWith("_stairs");
    }

    /** A full block (stops light, a whole cube): what a zombie spawns on, a lantern hangs from or stands on. */
    static boolean full(String s) {
        if (lightPasses(s) || s == null) return false;
        String n = id(s);
        return !(n.endsWith("_slab") || stairs(s) || n.contains("leaves") || n.endsWith("dirt_path") || n.endsWith("farmland") || n.endsWith("soul_sand")
                || n.endsWith("chest") || n.endsWith("lectern") || n.endsWith("_bed") || n.endsWith("water") || n.endsWith("lava") || n.endsWith("snow") || n.contains("anvil")
                || n.endsWith("cauldron") || n.endsWith("hopper") || n.endsWith("composter") || n.endsWith("grindstone") || n.endsWith("stonecutter") || n.endsWith("enchanting_table")
                || n.endsWith("daylight_detector") || n.endsWith("_head") || n.endsWith("_skull") || n.endsWith("cake") || n.endsWith("campfire") || n.endsWith("conduit")
                || n.endsWith("end_portal_frame") || n.endsWith("bamboo") || n.endsWith("cactus") || n.contains("sculk_sensor") || n.endsWith("decorated_pot") || n.endsWith("glass"));
    }

    /** A zombie may spawn on it (a full top). */
    static boolean spawnOn(String s) {
        if (s == null) return false;
        String n = id(s);
        if (n.contains("glass") || n.contains("leaves") || n.endsWith(":barrier") || n.endsWith(":bedrock") || n.endsWith("magma_block")) return false;
        return full(s) || slab(s, "top") || slab(s, "double") || stairs(s) && s.contains("half=top");
    }

    /** A post or a whole glass block: the middle of its top and its underside are there (a lantern hangs from it, stands on it). */
    static boolean post(String s) {
        String n = id(s);
        return n.endsWith("_wall") || n.contains("fence") && !n.contains("gate") || n.endsWith("iron_bars") || n.endsWith(":chain") || n.endsWith("glass") && !n.contains("pane");
    }

    /** A closed trapdoor in the given half (its face on that side whole). */
    static boolean trapdoor(String s, String half) {
        return s != null && id(s).endsWith("trapdoor") && s.contains("half=" + half) && s.contains("open=false");
    }

    /** A lantern hangs from it (its underside full at the middle): a bottom slab, stairs in the bottom half, a closed trapdoor below. */
    static boolean hangsFrom(String s) {
        return s != null && (full(s) || slab(s, "bottom") || slab(s, "double") || stairs(s) && s.contains("half=bottom") || trapdoor(s, "bottom") || post(s));
    }

    /** A lantern or torch stands on it (the middle of its top): a top slab, stairs upside down, a closed trapdoor above. */
    static boolean standsOn(String s) {
        return s != null && (full(s) || slab(s, "top") || slab(s, "double") || stairs(s) && s.contains("half=top") || trapdoor(s, "top") || post(s));
    }

    /** Something a wall banner or a wall torch hangs on. */
    static boolean solid(String s) {
        return !passable(s) && !id(s).contains("lantern") && !id(s).endsWith(":chain");
    }

    static boolean soil(String s) {
        String n = id(s);
        return n.endsWith("grass_block") || n.endsWith(":dirt") || n.endsWith("coarse_dirt") || n.endsWith("podzol") || n.endsWith("rooted_dirt") || n.endsWith("moss_block")
                || n.endsWith(":mud") || n.endsWith("farmland") || n.endsWith("mycelium") || n.endsWith(":sand") || n.endsWith("red_sand") || n.endsWith("terracotta");
    }

    static int emits(String s) {
        if (s == null) return 0;
        String n = id(s);
        if (n.endsWith("soul_lantern") || n.endsWith("soul_torch") || n.endsWith("soul_wall_torch")) return 10;
        if (n.endsWith("redstone_torch") || n.endsWith("redstone_wall_torch")) return s.contains("lit=false") ? 0 : 7;
        if (n.endsWith(":lantern") || n.endsWith("glowstone") || n.endsWith("sea_lantern") || n.endsWith("jack_o_lantern") || n.endsWith("shroomlight") || n.endsWith("froglight")
                || n.endsWith(":beacon") || n.endsWith(":lava") || n.endsWith(":fire") || n.endsWith("end_gateway")) return 15;
        if (n.endsWith(":torch") || n.endsWith(":wall_torch") || n.endsWith(":end_rod")) return 14;
        if (n.endsWith("campfire") || n.endsWith("redstone_lamp")) return s.contains("lit=true") ? 15 : 0;
        if (n.endsWith("furnace") || n.endsWith("smoker")) return s.contains("lit=true") ? 13 : 0;
        if (n.contains("candle") && !n.contains("cake")) {
            if (!s.contains("lit=true")) return 0;
            int k = s.indexOf("candles=");
            return k < 0 ? 3 : 3 * (s.charAt(k + 8) - '0');
        }
        if (n.endsWith("glow_lichen")) return 7;
        if (n.endsWith("sea_pickle")) return 6;
        if (n.endsWith("magma_block")) return 3;
        return 0;
    }

    // ------------------------------------------------------------------ the template's grid

    /** A template's cells in a box padded by one, states by index; null where the template has nothing. */
    static final class Grid {
        final int u0, v0, y0, nu, nv, ny;
        final String[] s;
        // Reused within one template only. One source, one light level lost per edge.
        private int[] frontier;
        private byte[] seen;

        Grid(int u0, int v0, int y0, int nu, int nv, int ny) {
            this.u0 = u0; this.v0 = v0; this.y0 = y0; this.nu = nu; this.nv = nv; this.ny = ny;
            s = new String[nu * nv * ny];
        }

        boolean in(int u, int y, int v) {
            return u >= u0 && v >= v0 && y >= y0 && u < u0 + nu && v < v0 + nv && y < y0 + ny;
        }

        int i(int u, int y, int v) {
            return ((y - y0) * nv + (v - v0)) * nu + (u - u0);
        }

        String get(int u, int y, int v) {
            return in(u, y, v) ? s[i(u, y, v)] : null;
        }

        void set(int u, int y, int v, String st) {
            s[i(u, y, v)] = st;
        }

        static Grid of(CityTemplates.Template t) {
            int umin = 0, vmin = 0, ymin = 0, umax = t.w - 1, vmax = t.d - 1, ymax = 0;
            short[] c = t.cells;
            for (int k = 0; k < c.length; k += 4) {
                umin = Math.min(umin, c[k]); umax = Math.max(umax, c[k]);
                ymin = Math.min(ymin, c[k + 1]); ymax = Math.max(ymax, c[k + 1]);
                vmin = Math.min(vmin, c[k + 2]); vmax = Math.max(vmax, c[k + 2]);
            }
            Grid g = new Grid(umin - 1, vmin - 1, ymin - 1, umax - umin + 3, vmax - vmin + 3, ymax - ymin + 3);
            for (int k = 0; k < c.length; k += 4) g.set(c[k], c[k + 1], c[k + 2], CityTemplates.state(c[k + 3]));
            return g;
        }
    }

    static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Block light over the grid from every source in it (BFS, a step one less, only through cells light passes). */
    static int[] light(Grid g) {
        int[] l = new int[g.s.length];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int y = g.y0; y < g.y0 + g.ny; y++)
            for (int v = g.v0; v < g.v0 + g.nv; v++)
                for (int u = g.u0; u < g.u0 + g.nu; u++) {
                    int e = emits(g.get(u, y, v));
                    if (e > 0) { l[g.i(u, y, v)] = e; q.add(new int[]{u, y, v}); }
                }
        spread(g, l, q);
        return l;
    }

    static void spread(Grid g, int[] l, ArrayDeque<int[]> q) {
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int lv = l[g.i(c[0], c[1], c[2])] - 1;
            if (lv <= 0) continue;
            for (int[] d : SIDES) {
                int u = c[0] + d[0], y = c[1] + d[1], v = c[2] + d[2];
                if (!g.in(u, y, v) || !lightPasses(g.get(u, y, v))) continue;
                int i = g.i(u, y, v);
                if (l[i] >= lv) continue;
                l[i] = lv;
                q.add(new int[]{u, y, v});
            }
        }
    }

    /** A cell a zombie could spawn on inside: feet and head free, a full top under it, a roof somewhere over it. */
    static boolean standable(Grid g, int u, int y, int v) {
        if (!passable(g.get(u, y, v)) || !passable(g.get(u, y + 1, v)) || !spawnOn(g.get(u, y - 1, v))) return false;
        for (int k = y + 2; k < g.y0 + g.ny; k++) if (roof(g.get(u, k, v))) return true;
        return false;
    }

    /** The dark cells a zombie could spawn on, in a fixed order (y, v, u). */
    static List<int[]> dark(Grid g, int[] l) {
        List<int[]> out = new ArrayList<>();
        for (int y = g.y0 + 1; y < g.y0 + g.ny - 1; y++)
            for (int v = g.v0; v < g.v0 + g.nv; v++)
                for (int u = g.u0; u < g.u0 + g.nu; u++)
                    if (l[g.i(u, y, v)] == 0 && standable(g, u, y, v)) out.add(new int[]{u, y, v});
        return out;
    }

    // ------------------------------------------------------------------ what would fall

    /** The facing of a state ("north" ..), or null. */
    static String facing(String s) {
        int k = s == null ? -1 : s.indexOf("facing=");
        if (k < 0) return null;
        int e = k + 7;
        while (e < s.length() && Character.isLetter(s.charAt(e))) e++;
        return s.substring(k + 7, e);
    }

    /** Template frame: north is -v, east +u. */
    static int[] step(String facing) {
        switch (facing) {
            case "north": return new int[]{0, -1};
            case "south": return new int[]{0, 1};
            case "east": return new int[]{1, 0};
            default: return new int[]{-1, 0};
        }
    }

    static String opposite(String facing) {
        switch (facing) {
            case "north": return "south";
            case "south": return "north";
            case "east": return "west";
            default: return "east";
        }
    }

    /** Whether the block at (u, y, v) would fall at an update beside it (the rules the game keeps for these blocks). */
    static boolean weak(Grid g, int u, int y, int v) {
        String s = g.get(u, y, v);
        if (s == null) return false;
        String n = id(s);
        if (n.endsWith("_wall_banner") || n.endsWith("wall_torch") || n.endsWith("_wall_sign")) {
            String f = facing(s);
            if (f == null) return false;
            int[] d = step(f);
            return !solid(g.get(u - d[0], y, v - d[1]));
        }
        if (n.endsWith("_banner")) return !solid(g.get(u, y - 1, v));
        if (n.endsWith(":torch") || n.endsWith("soul_torch") || n.endsWith("redstone_torch")) return !standsOn(g.get(u, y - 1, v));
        if (n.endsWith("lantern") && !n.contains("jack") && !n.contains("sea_lantern")) return s.contains("hanging=true") ? !hangsFrom(g.get(u, y + 1, v)) : !standsOn(g.get(u, y - 1, v));
        if (n.endsWith("dirt_path")) { String a = g.get(u, y + 1, v); return !airish(a) && !passable(a) && !id(a).contains("fence_gate"); }
        if (plant(s)) { String b = g.get(u, y - 1, v); return !soil(b) && !id(b).equals(n); }   // a tall plant's top on its foot
        return false;
    }

    static int weakCount(Grid g) {
        int n = 0;
        for (int y = g.y0; y < g.y0 + g.ny; y++)
            for (int v = g.v0; v < g.v0 + g.nv; v++)
                for (int u = g.u0; u < g.u0 + g.nu; u++) if (weak(g, u, y, v)) n++;
        return n;
    }

    // ------------------------------------------------------------------ the patch

    static Patch make(CityTemplates.Template t) {
        Grid g = Grid.of(t);
        Patch p = new Patch();
        java.util.LinkedHashMap<Long, String> put = new java.util.LinkedHashMap<>();
        p.weakBefore = weakCount(g);
        fix(g, put, p);
        p.weakAfter = weakCount(g);
        int[] l = light(g);
        List<int[]> dark = dark(g, l);
        p.darkBefore = dark.size();
        int guard = 0;
        while (!dark.isEmpty() && guard++ < 2000) {
            int[] c = dark.get(0);
            int[] lamp = hang(g, l, c);
            String st = HANG;
            if (lamp == null && (lamp = stand(g, l, c, true)) != null) { st = STAND; p.corner++; }
            if (lamp == null) {                                     // a torch on a wall (nothing to bump into)
                int[] tw = torch(g, l, c);
                if (tw != null) { lamp = new int[]{tw[0], tw[1], tw[2]}; st = "minecraft:wall_torch[facing=" + FACES[tw[3]] + "]"; p.torches++; }
            }
            if (lamp == null && (lamp = stand(g, l, c, false)) != null) st = STAND;
            if (lamp == null) { lamp = c; st = STAND; p.onCell++; }
            g.set(lamp[0], lamp[1], lamp[2], st);
            put.put(key(lamp[0], lamp[1], lamp[2]), st);
            p.lamps++;
            if (st.equals(STAND)) p.standing++;
            l[g.i(lamp[0], lamp[1], lamp[2])] = emits(st);
            ArrayDeque<int[]> q = new ArrayDeque<>();
            q.add(lamp);
            spread(g, l, q);
            dark.removeIf(d -> l[g.i(d[0], d[1], d[2])] > 0 || !standable(g, d[0], d[1], d[2]));   // a lamp makes no new place to stand
        }
        p.darkAfter = dark.size();
        for (Map.Entry<Long, String> e : put.entrySet()) {
            long k = e.getKey();
            p.at.add(new int[]{(short) (k >> 32), (short) (k >> 16), (short) k});
            p.states.add(e.getValue());
        }
        return p;
    }

    // ------------------------------------------------------------------ for the gates (CityLightChecks)

    /** A template's cells with its patch over them. */
    public interface Lookup { String at(int u, int y, int v); }

    public static Lookup patched(CityTemplates.Template t) {
        Grid g = Grid.of(t);
        Patch p = patch(t);
        for (int i = 0; i < p.at.size(); i++) { int[] c = p.at.get(i); g.set(c[0], c[1], c[2], p.states.get(i)); }
        return g::get;
    }

    /** The template with its patch, worked out afresh: {dark cells a zombie could spawn on inside, blocks that would fall}. */
    public static int[] check(CityTemplates.Template t) {
        Grid g = Grid.of(t);
        Patch p = patch(t);
        for (int i = 0; i < p.at.size(); i++) { int[] c = p.at.get(i); g.set(c[0], c[1], c[2], p.states.get(i)); }
        return new int[]{dark(g, light(g)).size(), weakCount(g)};
    }

    /** The template alone: {dark cells, blocks that would fall}. */
    public static int[] unpatched(CityTemplates.Template t) {
        Grid g = Grid.of(t);
        return new int[]{dark(g, light(g)).size(), weakCount(g)};
    }

    /**
     * A house of the plan (a template's: "rt:" types): {its patch's lamps and chains due on its lot, those the plan has not got as
     * the patch put them}.
     */
    public static int[] inPlan(CityPlan plan, CityPlan.House h) {
        if (!h.type.startsWith("rt:")) return new int[]{0, 0};
        CityTemplates.Template t = CityHouses.template(h.type);
        Patch p = patch(t);
        CityHouses.Local l = new CityHouses.Local(h.rect, h.facing, h.floor);
        int due = 0, missing = 0;
        for (int i = 0; i < p.at.size(); i++) {
            String st = p.states.get(i);
            if (!st.contains("lantern") && !st.contains("chain")) continue;
            int[] c = p.at.get(i);
            if (c[2] >= l.d) continue;
            int x = l.x(c[0], c[2]), z = l.z(c[0], c[2]);
            Integer kind = plan.streetKind.get(CityPlan.cell(x, z));
            if (kind != null && kind != 1 && kind != 3) continue;
            due++;
            if (!CityTemplates.turn(st, h.facing).equals(plan.get(x, h.floor + c[1], z))) missing++;
        }
        return new int[]{due, missing};
    }

    static long key(int u, int y, int v) {
        return ((long) (u & 0xffff) << 32) | ((long) (y & 0xffff) << 16) | (v & 0xffff);
    }

    /** The blocks that would fall: turned round, given a chain, made coarse dirt, or taken away. */
    static void fix(Grid g, Map<Long, String> put, Patch p) {
        for (int y = g.y0; y < g.y0 + g.ny; y++)
            for (int v = g.v0; v < g.v0 + g.nv; v++)
                for (int u = g.u0; u < g.u0 + g.nu; u++) {
                    if (!weak(g, u, y, v)) continue;
                    String s = g.get(u, y, v), n = id(s), to = AIR;
                    if (n.endsWith("_wall_banner") || n.endsWith("wall_torch") || n.endsWith("_wall_sign")) {
                        String f = facing(s);
                        int[] d = step(f);
                        if (solid(g.get(u + d[0], y, v + d[1]))) to = s.replace("facing=" + f, "facing=" + opposite(f));
                    } else if (n.endsWith("dirt_path")) {
                        to = "minecraft:coarse_dirt";
                    } else if (n.endsWith("lantern") && s.contains("hanging=true")) {
                        int top = -1;
                        for (int k = y + 1; k <= y + 8 && top < 0; k++) if (!airish(g.get(u, k, v))) top = k;
                        if (top > 0 && hangsFrom(g.get(u, top, v))) {
                            for (int k = y + 1; k < top; k++) { g.set(u, k, v, CHAIN); put.put(key(u, k, v), CHAIN); }
                            p.fixed++;
                            continue;
                        }
                        if (standsOn(g.get(u, y - 1, v))) to = s.replace("hanging=true", "hanging=false");
                    } else if (n.endsWith("lantern")) {
                        if (hangsFrom(g.get(u, y + 1, v))) to = s.replace("hanging=false", "hanging=true");
                    }
                    g.set(u, y, v, to);
                    put.put(key(u, y, v), to);
                    p.fixed++;
                }
    }

    /** Doors, stairs and ladders within two of (u, y, v) at its height or one under: no lamp stood there. */
    static boolean nearWay(Grid g, int u, int y, int v) {
        for (int du = -2; du <= 2; du++)
            for (int dv = -2; dv <= 2; dv++)
                for (int dy = -1; dy <= 1; dy++) {
                    String s = g.get(u + du, y + dy, v + dv);
                    if (s == null) continue;
                    String n = id(s);
                    if (n.endsWith("_door") || stairs(s) && Math.abs(du) + Math.abs(dv) <= 2 || n.endsWith(":ladder")) return true;
                }
        return false;
    }

    /** How many dark cells a lamp at (u, y, v) would light, if it lights {@code c} (0 when not). */
    static int reach(Grid g, int[] l, int u, int y, int v, int[] c) {
        return reach(g, l, u, y, v, c, 15);
    }

    static int reach(Grid g, int[] l, int u, int y, int v, int[] c, int level) {
        if (g.frontier == null) {
            g.frontier = new int[g.s.length + 1];
            g.seen = new byte[g.s.length];
        }
        // FIFO with uniform costs visits each cell at its brightest level first.
        int[] q = g.frontier;
        byte[] seen = g.seen;
        int head = 0, tail = 1;
        q[0] = g.i(u, y, v);
        // A wall torch candidate may sit just outside the grid. Its first
        // expansion uses the supplied coordinates, not a wrapped flat index.
        boolean indexed = q[0] >= 0 && q[0] < seen.length;
        if (indexed) seen[q[0]] = 1;
        boolean hitC = u == c[0] && y == c[1] && v == c[2];
        int lit = hitC ? 1 : 0;
        while (head < tail && level-- > 1) {
            int end = tail;
            while (head < end) {
                int cell = q[head++], row = cell / g.nu;
                int x0 = g.u0 + cell % g.nu, y0 = g.y0 + row / g.nv, z0 = g.v0 + row % g.nv;
                if (head == 1) { x0 = u; y0 = y; z0 = v; }
                for (int[] d : SIDES) {
                    int x = x0 + d[0], yy = y0 + d[1], z = z0 + d[2];
                    if (!g.in(x, yy, z)) continue;
                    int i = g.i(x, yy, z);
                    if (seen[i] != 0 || !lightPasses(g.s[i])) continue;
                    seen[i] = 1;
                    q[tail++] = i;
                    if (l[i] == 0 && standable(g, x, yy, z)) {
                        lit++;
                        if (x == c[0] && yy == c[1] && z == c[2]) hitC = true;
                    }
                }
            }
        }
        for (int i = indexed ? 0 : 1; i < tail; i++) seen[q[i]] = 0;
        return hitC ? lit : 0;
    }

    /** The best ceiling to hang a lantern from round the dark cell c: two clear over its floor, over no stair. */
    static int[] hang(Grid g, int[] l, int[] c) {
        int[] best = null;
        int bestLit = 0;
        for (int du = -REACH; du <= REACH; du++)
            for (int dv = -REACH; dv <= REACH; dv++) {
                if (Math.abs(du) + Math.abs(dv) > REACH) continue;
                int u = c[0] + du, v = c[2] + dv;
                int top = -1;
                for (int y = c[1]; y < c[1] + 9 && top < 0; y++) if (y > c[1] + 1 && !passable(g.get(u, y, v))) top = y;
                if (top < 0 || top - 1 < c[1] + 2 || !airish(g.get(u, top - 1, v)) || !hangsFrom(g.get(u, top, v))) continue;
                boolean overWay = false;
                for (int y = c[1] - 1; y < top && !overWay; y++) { String s = g.get(u, y, v); if (stairs(s) || id(s).endsWith(":ladder") || id(s).endsWith("_door")) overWay = true; }
                if (overWay) continue;
                int lit = reach(g, l, u, top - 1, v, c);
                if (lit > bestLit) { bestLit = lit; best = new int[]{u, top - 1, v}; }
            }
        return best;
    }

    static final String[] FACES = {"south", "north", "east", "west"};
    static final int[][] AWAY = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};

    /** A torch on a wall round c on its floor: {u, y, v, index in FACES} (the wall behind it whole). */
    static int[] torch(Grid g, int[] l, int[] c) {
        int[] best = null;
        int bestLit = 0;
        for (int du = -REACH; du <= REACH; du++)
            for (int dv = -REACH; dv <= REACH; dv++) {
                if (Math.abs(du) + Math.abs(dv) > REACH) continue;
                int u = c[0] + du, v = c[2] + dv;
                for (int y = c[1]; y <= c[1] + 1; y++) {
                    if (!airish(g.get(u, y, v))) continue;
                    for (int f = 0; f < 4; f++) {
                        if (!full(g.get(u - AWAY[f][0], y, v - AWAY[f][1]))) continue;
                        int lit = reach(g, l, u, y, v, c, 14);
                        if (lit > bestLit) { bestLit = lit; best = new int[]{u, y, v, f}; }
                        break;
                    }
                }
            }
        return best;
    }

    /** A lantern stood round c on its floor: in a corner (two walls beside it) off the doors and stairs ({@code corner}), else anywhere off them. */
    static int[] stand(Grid g, int[] l, int[] c, boolean corner) {
        int[] best = null;
        int bestLit = 0;
        for (int du = -REACH; du <= REACH; du++)
            for (int dv = -REACH; dv <= REACH; dv++) {
                if (Math.abs(du) + Math.abs(dv) > REACH) continue;
                int u = c[0] + du, v = c[2] + dv, y = c[1];
                if (!airish(g.get(u, y, v)) || !standsOn(g.get(u, y - 1, v)) || nearWay(g, u, y, v)) continue;
                if (corner) {
                    int walls = 0;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!passable(g.get(u + d[0], y, v + d[1]))) walls++;
                    if (walls < 2) continue;
                }
                int lit = reach(g, l, u, y, v, c);
                if (lit > bestLit) { bestLit = lit; best = new int[]{u, y, v}; }
            }
        return best;
    }
}
