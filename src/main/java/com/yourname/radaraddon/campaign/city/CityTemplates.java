package com.yourname.radaraddon.campaign.city;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * CITY-6: the Rotterdam sample board's buildings as block templates (tools/ai/city_art_export.py runs the Python prototype behind
 * the "鹿特丹城市样稿" artifact and writes radaraddon/city/rotterdam.bin). One template is one lot in the lot frame CityHouses.Local
 * uses: x along the street (u), z from the front into the lot (v; -1 is the pavement), y from the ground floor; block states are
 * written for a lot facing north and turned with the lot. Pure Java, read once from the classpath (mod jar in game, the resources
 * folder offline).
 */
public final class CityTemplates {
    private CityTemplates() {}

    public static final String RESOURCE = "/radaraddon/city/rotterdam.bin";

    public static final class Template {
        public final int index;
        public final String name, kind;
        public final boolean terrace;
        public final int w, d, h, doorX, doorY, doorZ;
        /** CITY-7: depth of the building itself (beyond it only the back yard): a lot may be cut back to this to fit a block. */
        public int core;
        /** x, y, z, palette index per cell. */
        public final short[] cells;

        Template(int index, String name, String kind, boolean terrace, int w, int d, int h, int doorX, int doorY, int doorZ, short[] cells) {
            this.index = index; this.name = name; this.kind = kind; this.terrace = terrace;
            this.w = w; this.d = d; this.h = h; this.doorX = doorX; this.doorY = doorY; this.doorZ = doorZ; this.cells = cells;
        }

        public int size() {
            return cells.length / 4;
        }
    }

    private static List<String> palette;
    private static List<Template> all;
    private static Map<String, List<Template>> byKind;

    public static synchronized List<Template> all() {
        if (all == null) load();
        return all;
    }

    /** Templates of one street character: main, upper, branch, cliff, harbour, plaza (public buildings). */
    public static List<Template> kind(String kind) {
        all();
        return byKind.getOrDefault(kind, Collections.emptyList());
    }

    public static Template get(int index) {
        return all().get(index);
    }

    public static String state(int paletteIndex) {
        return palette.get(paletteIndex);
    }

    private static void load() {
        try (InputStream raw = CityTemplates.class.getResourceAsStream(RESOURCE)) {
            if (raw == null) throw new IllegalStateException("city templates missing: " + RESOURCE);
            DataInputStream in = new DataInputStream(new GZIPInputStream(raw));
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (magic[0] != 'R' || magic[1] != 'T' || magic[2] != 'C' || magic[3] != '1') throw new IOException("bad city template header");
            int version = in.readInt();
            if (version != 1) throw new IOException("city template version " + version);
            int pn = in.readInt();
            List<String> pal = new ArrayList<>(pn);
            for (int i = 0; i < pn; i++) pal.add(in.readUTF());
            int tn = in.readInt();
            List<Template> ts = new ArrayList<>(tn);
            Map<String, List<Template>> kinds = new HashMap<>();
            for (int t = 0; t < tn; t++) {
                String name = in.readUTF(), kind = in.readUTF();
                boolean terrace = in.readByte() != 0;
                int w = in.readShort(), d = in.readShort(), h = in.readShort(), dx = in.readShort(), dy = in.readShort(), dz = in.readShort();
                int n = in.readInt();
                short[] cells = new short[n * 4];
                for (int i = 0; i < cells.length; i++) cells[i] = in.readShort();
                Template tp = new Template(t, name, kind, terrace, w, d, h, dx, dy, dz, cells);
                int core = Math.min(d, dz + 2);
                for (int i = 0; i < cells.length; i += 4)
                    if (cells[i + 1] >= 3 && !pal.get(cells[i + 3]).endsWith(":air")) core = Math.max(core, cells[i + 2] + 1);
                tp.core = Math.min(d, core);
                ts.add(tp);
                kinds.computeIfAbsent(kind, k -> new ArrayList<>()).add(tp);
            }
            // CITY-38: the town's high buildings, made here (CityTowers), their states added to the palette
            Map<String, Integer> idx = new HashMap<>();
            for (int i = 0; i < pal.size(); i++) idx.putIfAbsent(pal.get(i), i);
            for (Template tp : CityTowers.templates(ts.size(), st -> idx.computeIfAbsent(st, k -> { pal.add(k); return pal.size() - 1; }))) {
                ts.add(tp);
                kinds.computeIfAbsent(tp.kind, k -> new ArrayList<>()).add(tp);
            }
            // CITY-42: the big buildings of a city fought over street by street (CityGrand), after the towers (their indices kept)
            for (Template tp : CityGrand.templates(ts.size(), st -> idx.computeIfAbsent(st, k -> { pal.add(k); return pal.size() - 1; }))) {
                ts.add(tp);
                kinds.computeIfAbsent(tp.kind, k -> new ArrayList<>()).add(tp);
            }
            // CITY-44: the town's showpieces (CityArt), after the big buildings (their indices kept)
            for (Template tp : CityArt.templates(ts.size(), st -> idx.computeIfAbsent(st, k -> { pal.add(k); return pal.size() - 1; }))) {
                ts.add(tp);
                kinds.computeIfAbsent(tp.kind, k -> new ArrayList<>()).add(tp);
            }
            // CITY-45: the capital's ruins (CityRuins), after the showpieces (their indices kept)
            for (Template tp : CityRuins.templates(ts.size(), st -> idx.computeIfAbsent(st, k -> { pal.add(k); return pal.size() - 1; }))) {
                ts.add(tp);
                kinds.computeIfAbsent(tp.kind, k -> new ArrayList<>()).add(tp);
            }
            palette = pal;
            byKind = kinds;
            all = ts;
        } catch (IOException e) {
            throw new IllegalStateException("city templates unreadable: " + e, e);
        }
    }

    // ------------------------------------------------------------------ turning a north-facing block state with the lot

    private static final String[] DIRS = {"north", "east", "south", "west"};
    private static final Map<String, String>[] TURNED = newMaps();

    @SuppressWarnings("unchecked")
    private static Map<String, String>[] newMaps() {
        Map<String, String>[] m = new Map[4];
        for (int i = 0; i < 4; i++) m[i] = new HashMap<>();
        return m;
    }

    /** {@code state} (written for a lot facing north) for a lot facing {@code facing} (0 N, 1 E, 2 S, 3 W): turned clockwise. */
    public static String turn(String state, int facing) {
        facing = Math.floorMod(facing, 4);
        if (facing == 0) return state;
        Map<String, String> cache = TURNED[facing];
        synchronized (cache) {
            String got = cache.get(state);
            if (got == null) { got = doTurn(state, facing); cache.put(state, got); }
            return got;
        }
    }

    private static int dir(String s) {
        for (int i = 0; i < 4; i++) if (DIRS[i].equals(s)) return i;
        return -1;
    }

    static String doTurn(String state, int facing) {
        int b = state.indexOf('[');
        if (b < 0) return state;
        String base = state.substring(0, b);
        String[] props = state.substring(b + 1, state.length() - 1).split(",");
        StringBuilder sb = new StringBuilder(base).append('[');
        for (int i = 0; i < props.length; i++) {
            String[] kv = props[i].split("=", 2);
            String k = kv[0], v = kv.length > 1 ? kv[1] : "";
            int dk = dir(k);
            if (dk >= 0) k = DIRS[(dk + facing) % 4];                                  // connection sides (tripwire)
            else if (k.equals("facing") && dir(v) >= 0) v = DIRS[(dir(v) + facing) % 4];
            else if (k.equals("axis") && facing % 2 == 1 && !v.equals("y")) v = v.equals("x") ? "z" : "x";
            else if (k.equals("shape") && facing % 2 == 1) v = v.equals("north_south") ? "east_west" : v.equals("east_west") ? "north_south" : v;
            else if (k.equals("rotation")) v = Integer.toString((Integer.parseInt(v) + 4 * facing) % 16);
            if (i > 0) sb.append(',');
            sb.append(k).append('=').append(v);
        }
        return sb.append(']').toString();
    }
}
