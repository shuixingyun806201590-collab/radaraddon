package com.yourname.radaraddon.campaign.siege;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S2: a sector outline (block-corner loops, as the snapshot sends them: x0,z0,x1,z1,...) turned into filled spans per
 * block row, so the Xaero overlay fills a stepped, possibly concave sector with plain rectangles: row z covers [x0, x1) for each
 * pair. Built once when the outlines arrive; even-odd over every loop, so holes come out right. Pure Java, top-level.
 */
public final class SiegeSpans {
    /** First block row and, per row from it, the x pairs [x0, x1) filled. */
    public final int minZ;
    public final int[][] rows;

    private SiegeSpans(int minZ, int[][] rows) {
        this.minZ = minZ;
        this.rows = rows;
    }

    /** Pairs for block row z (empty outside). */
    public int[] row(int z) {
        int i = z - minZ;
        return i < 0 || i >= rows.length ? EMPTY : rows[i];
    }

    static final int[] EMPTY = new int[0];

    public static SiegeSpans of(List<int[]> loops) {
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] l : loops) for (int k = 1; k < l.length; k += 2) { minZ = Math.min(minZ, l[k]); maxZ = Math.max(maxZ, l[k]); }
        if (minZ > maxZ) return new SiegeSpans(0, new int[0][]);
        int n = maxZ - minZ;
        List<List<Integer>> cross = new ArrayList<>(n);
        for (int i = 0; i < n; i++) cross.add(new ArrayList<>());
        for (int[] l : loops) {
            int m = l.length / 2;
            for (int k = 0; k < m; k++) {
                int x0 = l[2 * k], z0 = l[2 * k + 1], x1 = l[2 * ((k + 1) % m)], z1 = l[2 * ((k + 1) % m) + 1];
                if (x0 != x1 || z0 == z1) continue;   // only vertical edges cross a row
                for (int z = Math.min(z0, z1); z < Math.max(z0, z1); z++) cross.get(z - minZ).add(x0);
            }
        }
        int[][] rows = new int[n][];
        for (int i = 0; i < n; i++) {
            List<Integer> xs = cross.get(i);
            xs.sort(null);
            int[] r = new int[xs.size() - xs.size() % 2];
            for (int k = 0; k < r.length; k++) r[k] = xs.get(k);
            rows[i] = r;
        }
        return new SiegeSpans(minZ, rows);
    }

    /** Filled cells (for the checks). */
    public long cells() {
        long c = 0;
        for (int[] r : rows) for (int k = 0; k + 1 < r.length; k += 2) c += r[k + 1] - r[k];
        return c;
    }
}
