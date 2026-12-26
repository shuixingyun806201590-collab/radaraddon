package com.yourname.radaraddon.worldgen.continent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntPredicate;

/** The text sketches are decoded once, never per chunk. Only small primitive buffers
 * are mutable, and are private to the placing worker. The empty border is also used
 * for checking the 26 neighbours of a branch before committing any writes. */
final class ArtisanTree {
    static final int SIDE = 31, SLICE = SIDE * SIDE;
    static final int[] FACES = {1, -1, SIDE, -SIDE, SLICE, -SLICE};
    static final byte LOG = -1, BUD = 7, FLOWER = 8;
    private static final String SUPPORT = "NESW";
    static final int[] OFFSET = {-SIDE, 1, SIDE, -1};
    static final byte VINE = 9, ATTACHED = 13;
    static final Map<String, int[]> DESIGNS = readDesigns();
    static final int LIMIT = DESIGNS.values().stream().mapToInt(a -> a.length).max().orElseThrow();
    static final int MAX_LEAVES = 640;

    final byte[] cells = new byte[SLICE * 30];
    final int[] order = new int[LIMIT];
    private final int[] touched = new int[LIMIT];
    private final byte[] detail = new byte[cells.length];
    final int[] vines = new int[LIMIT];
    int logs, size, hanging;
    int buds() { return used - logs - hanging; }
    private int used;

    // Sample within a species, leaving the biome's native tree selection intact.
    static String choose(ForestCrown.Form form, int roll) {
        return switch (form) {
            case OAK -> roll < 42 ? "oak_a" : roll < 74 ? "oak_b" : "oak_c";
            case OLD_OAK -> roll < 48 ? "oak_a" : roll < 65 ? "oak_b" : "oak_c";
            case SWAMP -> "oak_d";
            case BIRCH -> roll < 60 ? "birch" : "birch_bend";
            case CHERRY -> roll < 57 ? "cherry" : "cherry_falls";
            case DARK_OAK -> roll < 55 ? "dark_oak" : "dark_spire";
            case AZALEA -> "azalea";
            case BUSH -> "bush";
            case ACACIA -> "acacia";
            case JUNGLE -> "jungle";
            case EMERGENT -> "emergent";
            case MANGROVE -> "mangrove";
            case SPRUCE -> "spruce";
            case PINE -> "pine";
            case GIANT_SPRUCE -> "giant_spruce";
            case GIANT_PINE -> "giant_pine";
        };
    }

    static int scale(ForestCrown.Form form, int roll) {
        return switch (form) {
            case GIANT_SPRUCE, GIANT_PINE, EMERGENT, OLD_OAK -> roll < 62 ? 2 : 1;
            case BUSH, AZALEA, MANGROVE, SWAMP, ACACIA, CHERRY -> roll < 43 ? 2 : roll < 86 ? 1 : 0;
            default -> roll < 19 ? 2 : roll < 66 ? 1 : 0;
        };
    }

    static int index(int x, int y, int z) { return (y + 1) * SLICE + (z + 15) * SIDE + x + 15; }
    static int x(int p) { return p % SIDE - 15; }
    static int y(int p) { return p / SLICE - 1; }
    static int z(int p) { return p / SIDE % SIDE - 15; }
    boolean flowering(int p) { return detail[p] == FLOWER; }
    int support(int p) { return detail[p] - VINE; }
    boolean attached(int p) { return cells[p] == ATTACHED; }
    void attach(int p) { cells[p] = ATTACHED; }
    boolean canHang(int p) {
        int face = support(p);
        return leaf(p + OFFSET[face]) || attached(p + SLICE) && support(p + SLICE) == face;
    }
    boolean leaf(int p) { return cells[p] > 0 && cells[p] <= 6; }

    // Samples use positive 2x2 feet. Rotating about (0,0) keeps every anchor centered
    // on the candidate and fits every branch, its checks and decorations in the 3x3.
    void grow(String name, int scale, int transform) {
        int[] sketch = DESIGNS.get(name);
        if (sketch == null) throw new IllegalArgumentException("Unknown tree " + name);
        grow(sketch, scale, transform);
    }

    void grow(String name, int scale, int transform, ForestCrown.Form form) {
        // V8 has already applied the size transform before routing support paths.
        grow(ArtisanCanopy.get(name, scale, form == ForestCrown.Form.OLD_OAK), 2, transform);
    }

    private void grow(int[] sketch, int scale, int transform) {
        for (int i = 0; i < used; i++) cells[touched[i]] = 0;
        logs = size = hanging = used = 0;
        int turns = transform & 3;
        boolean mirror = (transform & 4) != 0;
        for (int block : sketch) {
            int p = block & 0xffff;
            int x = x(p), z = z(p), y = y(p);
            byte kind = (byte) (block >> 16);
            if (kind >= VINE) {
                // Transform the support column first, then step out by one block.
                // This keeps thin strands on the outside even when the canopy shrinks.
                int anchor = p + OFFSET[kind - VINE];
                x = x(anchor);
                z = z(anchor);
            }
            if (scale < 2) {
                // Monotone integer maps preserve face adjacency. Keep the first three
                // layers distinct so a low fork cannot become a second grounded root.
                int factor = scale == 0 ? 5 : 7;
                x = Math.floorDiv(x * factor, 10);
                z = Math.floorDiv(z * factor, 10);
                if (y > 3) y = 3 + (y - 3) * (factor + 1) / 10;
            }
            if (mirror) x = -x;
            for (int i = 0; i < turns; i++) {
                int oldX = x;
                x = -z;
                z = oldX;
            }
            int q = index(x, y, z);
            if (kind >= VINE) {
                int face = kind - VINE;
                face = ((mirror ? -face : face) + turns) & 3;
                q -= OFFSET[face];
                if (cells[q] != 0) continue;
                kind = (byte) (VINE + face);
                vines[hanging++] = q;
            } else if (cells[q] >= VINE) {
                // Leaves / logs win over a compacted strand. Filter it out below.
                cells[q] = kind;
                detail[q] = kind;
                if (kind == LOG) order[logs++] = q;
                continue;
            }
            if (cells[q] == LOG) continue;
            if (cells[q] == 0) touched[used++] = q;
            if (kind == LOG) order[logs++] = q;
            cells[q] = kind;
            detail[q] = kind;
        }
        int n = 0;
        for (int i = 0; i < hanging; i++) if (cells[vines[i]] >= VINE) vines[n++] = vines[i];
        hanging = n;
    }

    // Recalculate distance after scaling and collision checks. A hidden leaf whose
    // only support was clipped is not emitted, even if the sketch included it.
    void connect(IntPredicate open) {
        size = logs;
        for (int i = 0; i < size; i++) {
            int p = order[i];
            if (cells[p] == 6) break;
            byte distance = (byte) (i < logs ? 1 : cells[p] + 1);
            for (int d : FACES) {
                int q = p + d;
                if (cells[q] != BUD && cells[q] != FLOWER) continue;
                if (!open.test(q)) { cells[q] = 0; continue; }
                cells[q] = distance;
                order[size++] = q;
            }
        }
    }

    private static Map<String, int[]> readDesigns() {
        Map<String, int[]> all = new HashMap<>();
        int[] entries = new int[2048];
        String name = null;
        int count = 0;
        String path = "/data/radaraddon/forest/crowns.txt";
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(ArtisanTree.class.getResourceAsStream(path), path), StandardCharsets.US_ASCII))) {
            for (String line; (line = in.readLine()) != null;) {
                if (line.isEmpty() || line.charAt(0) == ';') continue;
                if (line.charAt(0) == '[') {
                    if (name != null) all.put(name, Arrays.copyOf(entries, count));
                    name = line.substring(1, line.length() - 1);
                    count = 0;
                    continue;
                }
                String[] tokens = line.split(" ", 4);
                int y = Integer.parseInt(tokens[0]), z = Integer.parseInt(tokens[1]), x = Integer.parseInt(tokens[2]);
                for (int i = 0; i < tokens[3].length(); i++, x++) {
                    char c = tokens[3].charAt(i);
                    if (c == '.') continue;
                    int v = switch (c) {
                        case '#' -> LOG;
                        case '*' -> BUD;
                        case '+' -> FLOWER;
                        case 'N', 'E', 'S', 'W' -> VINE + SUPPORT.indexOf(c);
                        default -> throw new IllegalArgumentException("Invalid tree cell " + line);
                    };
                    if (y < 0 || y > 27 || Math.abs(x) > 14 || Math.abs(z) > 14)
                        throw new IllegalArgumentException("Outside crown bounds " + line);
                    entries[count++] = (v << 16) | index(x, y, z);
                }
            }
            if (name != null) all.put(name, Arrays.copyOf(entries, count));
            return Map.copyOf(all);
        } catch (IOException error) {
            throw new UncheckedIOException(path, error);
        }
    }
}
