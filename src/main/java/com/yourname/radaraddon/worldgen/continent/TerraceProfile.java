package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

/** Two bounded chamfer distance fields in fifths of a block. Propagate along
 * the same elevation only. Unlike radial probes this cannot miss a corner
 * between two sample directions. No allocations or world reads per pass. */
final class TerraceProfile {
    static final int RADIUS = 7, STRIDE = 16 + 2 * RADIUS;
    static final int FIELD = 16;
    private final byte far;
    final int stride;
    final int[] heights;
    private final byte[] down, up;

    TerraceProfile() { this(RADIUS); }

    TerraceProfile(int radius) {
        stride = 16 + radius * 2;
        far = (byte) (radius == FIELD ? 75 : 40);
        heights = new int[stride * stride];
        down = new byte[heights.length];
        up = new byte[heights.length];
    }

    void measure() {
        Arrays.fill(down, far);
        Arrays.fill(up, far);
        for (int z = 0; z < stride; z++) {
            for (int x = 0, p = z * stride; x < stride; x++, p++) {
                if (x > 0) relax(p, p - 1, 5);
                if (z == 0) continue;
                relax(p, p - stride, 5);
                if (x > 0) relax(p, p - stride - 1, 7);
                if (x + 1 < stride) relax(p, p - stride + 1, 7);
            }
        }
        for (int z = stride - 1; z >= 0; z--) {
            for (int x = stride - 1, p = z * stride + x; x >= 0; x--, p--) {
                if (x + 1 < stride) relax(p, p + 1, 5);
                if (z + 1 == stride) continue;
                relax(p, p + stride, 5);
                if (x > 0) relax(p, p + stride - 1, 7);
                if (x + 1 < stride) relax(p, p + stride + 1, 7);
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
        if (down[p] == far || up[p] == 0) return 8;
        int width = Math.min(far, down[p] + up[p] - 5);
        return Math.min(8, (8 * down[p] + width / 2) / width);
    }

    // V6 spreads a metre across a whole shelf. In broad fields a slowly varying
    // shoulder replaces the old fixed eight-block stair. Smooth the fractional
    // surface within a contour, without moving a cliff or lifting a low cell.
    int meadowAt(int p, int x, int z) {
        return down[p] == far || up[p] == 0 ? 8 : meadow(p, shoulder(x, z));
    }

    int meadow(int p, int width) {
        if (down[p] == far || up[p] == 0) return 8;
        int h = heights[p], total = fraction(p, width) * 4, weight = 4;
        for (int d = -1; d <= 1; d++) {
            int row = p + d * stride;
            for (int q = row - 1; q <= row + 1; q++) {
                if (q == p || heights[q] != h) continue;
                int k = q == row || d == 0 ? 2 : 1;
                total += k * fraction(q, width);
                weight += k;
            }
        }
        return Math.max(1, (total + weight * 16) / (weight * 32));
    }

    private int fraction(int p, int width) {
        if (down[p] == far || up[p] == 0) return 256;
        int span = Math.min(width, down[p] + up[p] - 5);
        return Math.min(256, (down[p] * 256 + span / 2) / span);
    }

    static int shoulder(int x, int z) {
        return (int) Math.round(65 + 6 * Math.sin(.091 * x + .048 * z)
                + 4 * Math.sin(.071 * z - .053 * x));
    }
}
