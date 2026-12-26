package com.yourname.radaraddon.worldgen.continent;

import java.util.HashSet;
import java.util.Locale;

import static com.yourname.radaraddon.worldgen.continent.ArtisanTree.x;
import static com.yourname.radaraddon.worldgen.continent.ArtisanTree.z;

/**
 * Standalone main. Use the mapped compile classpath plus main classes and src/main/resources.
 * No world or registries are started. Candidate counts precede the bank, soil and obstacle filters.
 */
public final class ForestSiteChecks {
    public static void main(String[] args) {
        var tree = new ArtisanTree();
        var shapes = new HashSet<ContinentForest.BankTree>();
        int glades = 0, samples = 0, transitions = 0, chunks = 0, sites = 0, willows = 0;
        for (long seed : new long[]{0, -34, 954032528468589L, Long.MAX_VALUE, Long.MIN_VALUE, -792353327}) {
            for (int cx = -40; cx < 40; cx++) for (int cz = -40; cz < 40; cz++) {
                chunks++;
                int candidates = 0;
                for (int u = 0; u < 16; u++) for (int v = 0; v < 16; v++) {
                    int wx = cx * 16 + u, wz = cz * 16 + v;
                    boolean glade = ContinentForest.glade(seed, wx, wz);
                    if (glade) glades++;
                    if (glade != ContinentForest.glade(seed, wx + 1, wz)) transitions++;
                    samples++;
                    if (!ContinentForest.riversideSite(seed, wx, wz)) continue;
                    if (++candidates > 1) throw new AssertionError("Multiple river trees in one chunk");
                    var shape = ContinentForest.bankTree(seed, wx, wz);
                    if (shape == null) throw new AssertionError("Candidate has no complete shape");
                    shapes.add(shape);
                    sites++;
                    if (shape.willow()) willows++;
                    checkRim(tree, shape, u, v);
                }
            }
        }
        // Sparse isolated holes and a natural glade can have the same area, but very different edge lengths.
        if (glades < .33 * samples || glades > .37 * samples || transitions > .05 * samples)
            throw new AssertionError("Unexpected glade area or fragmented edges");
        if (sites < .90 * chunks || willows < .3 * sites || willows > .7 * sites || shapes.size() != 24)
            throw new AssertionError("Unexpected candidate or species distribution");
        System.out.printf(Locale.ROOT, "columns=%d opening=%.3f%% transitions=%.3f%% chunks=%d candidates=%d"
                + " willow=%d birch=%d variants=%d%n", samples, 100.0 * glades / samples, 100.0 * transitions / samples,
                chunks, sites, willows, sites - willows, shapes.size());
    }

    private static void checkRim(ArtisanTree tree, ContinentForest.BankTree shape, int u, int v) {
        tree.grow(shape.willow() ? "oak_d" : "birch_bend", shape.scale(), shape.transform(),
                shape.willow() ? ForestCrown.Form.SWAMP : ForestCrown.Form.BIRCH);
        tree.connect(p -> true);
        if (shape.willow() && tree.hanging == 0) throw new AssertionError("Willow without curtains");
        for (int i = 0; i < tree.size + tree.hanging; i++) {
            int cell = i < tree.size ? tree.order[i] : tree.vines[i - tree.size];
            // Logs also read a complete 26-neighbour ring, including below buried terrace feet.
            int pad = i < tree.logs ? 1 : 0;
            int a = u + x(cell), b = v + z(cell);
            if (a < pad || b < pad || a > 15 - pad || b > 15 - pad)
                throw new AssertionError("Out-of-chunk river sketch " + shape + " at " + u + "," + v);
        }
    }
}
