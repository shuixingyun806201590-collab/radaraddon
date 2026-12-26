package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static com.yourname.radaraddon.worldgen.continent.ArtisanTree.*;

/** Derive the V8 silhouettes once from the original, unmodified drawings. In-world placement
 * only looks up a packed sketch, rotates it and rechecks leaf support after obstructions. */
final class ArtisanCanopy {
    // Class initialisation publishes all sizes atomically. Only the compiled arrays survive.
    // V7 calls the old three-argument grow() and never needs to initialise this class.
    private static final Map<String, int[][]> SKETCHES = new ArtisanCanopy().compile();
    private final byte[] shape = new byte[SLICE * 30], distance = new byte[shape.length];
    private final boolean[] keep = new boolean[shape.length];
    private final int[] queue = new int[shape.length], parent = new int[shape.length];
    private final int[] output = new int[LIMIT];
    private int leaves;

    static int[] get(String name, int scale, boolean old) {
        int[][] sizes = SKETCHES.get(name);
        if (sizes == null) throw new IllegalArgumentException("Unknown tree " + name);
        return sizes[scale + (old && sizes.length == 6 ? 3 : 0)];
    }

    private Map<String, int[][]> compile() {
        ArtisanTree base = new ArtisanTree();
        Map<String, int[][]> all = new HashMap<>();
        for (var entry : DESIGNS.entrySet()) {
            String name = entry.getKey();
            boolean oak = name.startsWith("oak_"), birch = name.startsWith("birch");
            int[][] sizes = new int[oak ? 6 : 3][];
            for (int i = 0; i < sizes.length; i++) {
                Arrays.fill(shape, (byte) 0);
                int scale = i % 3;
                if (oak || birch) {
                    hardwood(name, entry.getValue(), scale, i >= 3, birch);
                } else {
                    base.grow(name, scale, 0);
                    System.arraycopy(base.cells, 0, shape, 0, shape.length);
                    if (!name.endsWith("pine") && !name.endsWith("spruce") && !name.equals("bush")) {
                        int leader = base.order[0];
                        for (int j = 1; j < base.logs; j++)
                            if (y(base.order[j]) > y(leader)) leader = base.order[j];
                        layers(x(leader), y(leader) + 1, z(leader), 2.0 + scale, name.equals("acacia") ? 1 : 2, 27);
                    }
                }
                sizes[i] = finish();
            }
            all.put(name, sizes);
        }
        return Map.copyOf(all);
    }

    // Oak A spreads left, B leans downwind, C is upright and D carries a curtain of vines.
    // Keep the painted outline and lobe placement, but replace the heavy low scaffold.
    private void hardwood(String name, int[] source, int scale, boolean old, boolean birch) {
        int height = old ? 12 + scale * 2 : 10 + scale * 2 + (birch && scale == 2 ? 1 : 0);
        int fork = Math.max(6, (height * 3 + 4) / 5);
        int top = height - 1, leader = top - 2;
        boolean willow = name.equals("oak_d");
        int low = fork - (willow ? 3 : birch ? 2 : 1), min = 27, max = 0;
        for (int block : source) if (block >> 16 == BUD) {
            int level = y(block & 65535);
            min = Math.min(min, level);
            max = Math.max(max, level);
        }
        // Birch has a single slender stem. A slight lean is expressed in the foliage only.
        double span = birch ? .48 + .12 * scale : .55 + .17 * scale + (old ? .05 : 0);
        int lean = name.equals("oak_b") ? 2 : name.equals("birch_bend") ? 1 : 0;
        int shoulder = birch ? 3 + scale : 7 + scale * 4;
        for (int block : source) {
            int p = block & 65535;
            // Old branch silhouettes become soft foliage around the new scaffold.
            if (y(p) < min || block >> 16 >= VINE) continue;
            int dx = (int)Math.round(x(p) * span), dz = (int)Math.round(z(p) * span);
            int level = low + (int)Math.round((double)(y(p) - min) * (top - low) / (max - min));
            // The painted height range was compressed into a few rows. Roll down the
            // outer shoulders around each leader, keeping the off-centre tips distinct.
            int r2 = (dx - lean) * (dx - lean) + dz * dz;
            level = Math.max(low, level - Math.min(2, r2 / shoulder));
            shape[index(dx, level, dz)] = BUD;
        }
        for (int y = 0; y <= leader; y++) {
            shape[index(0, y, 0)] = LOG;
            if (old && y < fork) {
                shape[index(1, y, 0)] = LOG;
                shape[index(0, y, 1)] = LOG;
                shape[index(1, y, 1)] = LOG;
            }
        }
        if (birch) {
            layers(lean, leader, 0, 1.7 + .36 * scale, 2, top);
            tuft(-1, fork, 0, 1.5 + .24 * scale, 1.25, top);
            return;
        }
        // Each pair is a branch tip in the full-size drawing's XZ plane.
        int[] tips = switch (name) {
            case "oak_a" -> new int[]{-8,2, 6,-4, 7,2, -3,-5};
            case "oak_b" -> new int[]{9,-3, 8,3, -4,-2, 5,-6};
            case "oak_c" -> new int[]{-4,2, 4,0, 1,-4, 1,4};
            case "oak_d" -> new int[]{-6,-2, 7,3, -4,4, 5,-3};
            default -> throw new IllegalArgumentException(name);
        };
        int arms = (old ? 3 : 2) + (scale > 0 ? 1 : 0);
        for (int i = 0; i < arms; i++) {
            int x = (int)Math.round(tips[i * 2] * span), z = (int)Math.round(tips[i * 2 + 1] * span);
            int start = Math.min(leader, fork + i % 2);
            int end = Math.min(leader, start + 1 + i % 2);
            branch(x, z, start, end);
            tuft(x, end - (i & 1), z, 1.65 + .5 * scale, 1.66, top);
        }
        layers(lean, leader, 0, 2.55 + .72 * scale, 2, top);
        if (willow) curtains(fork, top);
    }

    // Advance one face at a time, with leafy undersides rather than visible log steps.
    private void branch(int x, int z, int start, int end) {
        int n = Math.abs(x) + Math.abs(z), a = 0, b = 0, h = start;
        for (int i = 1; i <= n; i++) {
            if (Math.abs(a) * n < i * Math.abs(x) - n / 2) a += Integer.signum(x);
            else b += Integer.signum(z);
            int p = index(a, h, b);
            shape[p] = LOG;
            if (shape[p - SLICE] == 0) shape[p - SLICE] = BUD;
            if ((h - start) * n < i * (end - start) - n / 2)
                shape[index(a, ++h, b)] = LOG;
        }
    }

    private void layers(int x, int y, int z, double span, int height, int top) {
        double r = span * 1.22;
        tuft(x, y, z, r, height, top);
        // A narrow cap and a lower, opposite lobe instead of a second, wide top shelf.
        tuft(x - 1, y + 1, z + 1, r * .51, height * .72, top);
        tuft(x + 1, y - 1, z - 1, r * .62, height * .92, top);
    }

    private void tuft(int x0, int y0, int z0, double r, double h, int top) {
        int w = (int)Math.ceil(r * 1.08), a = (int)Math.ceil(h * 1.08);
        for (int y = -a; y <= a; y++) for (int z = -w; z <= w; z++) for (int x = -w; x <= w; x++) {
            if (Math.abs(x0 + x) > 14 || Math.abs(z0 + z) > 14 || y0 + y < 1 || y0 + y > top) continue;
            int p = index(x0 + x, y0 + y, z0 + z);
            double d = (x * x + z * z) / (r * r) + y * y / (h * h);
            if (shape[p] == 0 && d < .86 + ((p * 0x9e3779b9) >>> 24) * .0012) shape[p] = BUD;
        }
    }

    private void curtains(int fork, int top) {
        for (int z = -12; z <= 12; z++) for (int x = -12; x <= 12; x++) {
            int base = index(x, 1, z);
            if ((base * 0x85ebca6b >>> 24) > 66) continue;
            for (int y = Math.max(3, fork - 3); y <= top; y++) {
                int p = index(x, y, z);
                if (shape[p] != BUD) continue;
                for (int k = 0; k < OFFSET.length; k++) {
                    int q = p - OFFSET[k];
                    if (shape[q] != 0) continue;
                    int length = Math.min(y - 1, 2 + (p & 3));
                    for (int j = 0; j < length && shape[q] == 0; j++, q -= SLICE)
                        shape[q] = (byte)(VINE + k);
                    break;
                }
                break;
            }
        }
    }

    // Work out shortest support paths once, during sketch creation. Reserve one or two
    // leaves above every exposed wooden tip before spending the budget on the silhouette.
    private int[] finish() {
        Arrays.fill(distance, (byte) 0);
        Arrays.fill(keep, false);
        int n = 0;
        for (int p = SLICE; p < shape.length - SLICE; p++) {
            if (shape[p] != LOG) continue;
            queue[n++] = p;
            if (shape[p + SLICE] == LOG) continue;
            for (int i = 1; i <= 2 && y(p) + i <= 27; i++) {
                int q = p + i * SLICE;
                if (shape[q] == LOG) break;
                if (shape[q] != FLOWER) shape[q] = BUD;
            }
        }
        int logs = n;
        for (int i = 0; i < n; i++) {
            int p = queue[i];
            if (distance[p] == 6) break;
            for (int d : FACES) {
                int q = p + d;
                if (distance[q] != 0 || shape[q] != BUD && shape[q] != FLOWER) continue;
                distance[q] = (byte)(distance[p] + 1);
                parent[q] = p;
                queue[n++] = q;
            }
        }
        leaves = 0;
        for (int i = 0; i < logs; i++) {
            int p = queue[i] + SLICE;
            if (y(p) <= 27 && distance[p] != 0) {
                reserve(p);
                if (y(p) < 27 && distance[p + SLICE] != 0) reserve(p + SLICE);
            }
        }
        // A straight truncation of the breadth-first list amputates every outer tuft.
        // Keep the high points of the remaining columns, then the supported interior.
        if (n - logs > MAX_LEAVES) {
            for (int j = 0; j < SLICE; j++) {
                for (int p = 28 * SLICE + j; p >= SLICE; p -= SLICE) {
                    if (distance[p] == 0) continue;
                    reserve(p);
                    break;
                }
            }
        }
        for (int i = logs; i < n && leaves < MAX_LEAVES; i++) reserve(queue[i]);
        int out = 0;
        for (int p = SLICE; p < shape.length - SLICE; p++) {
            if (shape[p] == LOG || shape[p] >= VINE || keep[p])
                output[out++] = (shape[p] << 16) | p;
        }
        return Arrays.copyOf(output, out);
    }

    private void reserve(int p) {
        if (keep[p] || leaves >= MAX_LEAVES) return;
        int count = 0;
        for (int q = p; distance[q] != 0 && !keep[q]; q = parent[q]) count++;
        if (leaves + count > MAX_LEAVES) return;
        while (distance[p] != 0 && !keep[p]) {
            keep[p] = true;
            leaves++;
            p = parent[p];
        }
    }
}
