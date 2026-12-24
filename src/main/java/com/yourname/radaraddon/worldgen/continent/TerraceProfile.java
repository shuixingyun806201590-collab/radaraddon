package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

/** Two bounded chamfer distance fields in fifths of a block. Propagate along
 * the same elevation only. Unlike radial probes this cannot miss a corner
 * between two sample directions. No allocations or world reads per pass. */
final class TerraceProfile {
    static final int RADIUS = 7, STRIDE = 16 + 2 * RADIUS;
    private static final byte FAR = 40;
    final int[] heights = new int[STRIDE * STRIDE];
    private final byte[] down = new byte[heights.length], up = new byte[heights.length];

    void measure() {
        Arrays.fill(down, FAR);
        Arrays.fill(up, FAR);
        for (int z = 0; z < STRIDE; z++) {
            for (int x = 0, p = z * STRIDE; x < STRIDE; x++, p++) {
                if (x > 0) relax(p, p - 1, 5);
                if (z == 0) continue;
                relax(p, p - STRIDE, 5);
                if (x > 0) relax(p, p - STRIDE - 1, 7);
                if (x + 1 < STRIDE) relax(p, p - STRIDE + 1, 7);
            }
        }
        for (int z = STRIDE - 1; z >= 0; z--) {
            for (int x = STRIDE - 1, p = z * STRIDE + x; x >= 0; x--, p--) {
                if (x + 1 < STRIDE) relax(p, p + 1, 5);
                if (z + 1 == STRIDE) continue;
                relax(p, p + STRIDE, 5);
                if (x > 0) relax(p, p + STRIDE - 1, 7);
                if (x + 1 < STRIDE) relax(p, p + STRIDE + 1, 7);
            }
        }
    }

    private void relax(int p, int q, int cost) {
        int delta = heights[q] - heights[p];
        if (delta == 0) {
            down[p] = (byte) Math.min(down[p], down[q] + cost);
            up[p] = (byte) Math.min(up[p], up[q] + cost);
        } else if (delta == -1) {
            down[p] = (byte) Math.min(down[p], cost);
        } else {
            // Stop a ramp before a cliff edge. Its outermost column stays full.
            up[p] = (byte) Math.min(up[p], Math.abs(delta) > 1 ? 0 : cost);
        }
    }

    /** Cut the high side only. Fit eight steps into the available shelf. */
    int layers(int p) {
        if (down[p] == FAR || up[p] == 0) return 8;
        int width = Math.min(FAR, down[p] + up[p] - 5);
        return Math.min(8, (8 * down[p] + width / 2) / width);
    }
}
