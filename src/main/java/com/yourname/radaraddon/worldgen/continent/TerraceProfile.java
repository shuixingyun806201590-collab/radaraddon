package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

/** Two bounded chamfer distance fields in fifths of a block. Propagate along
 * the same elevation only. Unlike radial probes this cannot miss a corner
 * between two sample directions. No allocations or world reads per pass. */
final class TerraceProfile {
    static final int RADIUS = 7, STRIDE = 16 + 2 * RADIUS;
    static final int FIELD = 16;
    private final short far;
    final int stride;
    final int[] heights;
    private final short[] down, up, surface;

    TerraceProfile() { this(RADIUS); }

    TerraceProfile(int radius) {
        stride = 16 + radius * 2;
        far = (short) (radius == FIELD ? stride * 10 : 40);
        heights = new int[stride * stride];
        down = new short[heights.length];
        up = new short[heights.length];
        surface = new short[heights.length];
    }

    void measure() {
        Arrays.fill(down, far);
        Arrays.fill(up, far);
        Arrays.fill(surface, (short) -1);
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
            down[p] = (short) Math.min(down[p], down[q] + cost);
            up[p] = (short) Math.min(up[p], up[q] + cost);
        } else if (delta == -1) {
            down[p] = (short) Math.min(down[p], cost);
        } else {
            // Stop a ramp before a cliff edge. Its outermost column stays full.
            up[p] = (short) Math.min(up[p], Math.abs(delta) > 1 ? 0 : cost);
        }
    }

    /** Cut the high side only. Fit eight steps into the available shelf. */
    int layers(int p) {
        if (down[p] == far || up[p] == 0) return 8;
        int width = Math.min(far, down[p] + up[p] - 5);
        return Math.min(8, (8 * down[p] + width / 2) / width);
    }

    boolean oneSided(int p) {
        return up[p] > 0 && ((down[p] == far) != (up[p] == far));
    }

    // On the far half of a broad slope only the higher step may remain in
    // the window. Do not carve a plain merely because it borders higher land.
    int downhillStep(int p) {
        if (down[p] < far) return 0;
        if (up[p+1] > up[p] && heights[p+1] == heights[p]) return 1;
        if (up[p-1] > up[p] && heights[p-1] == heights[p]) return -1;
        if (up[p+stride] > up[p] && heights[p+stride] == heights[p]) return stride;
        if (up[p-stride] > up[p] && heights[p-stride] == heights[p]) return -stride;
        return 0;
    }

    // A column y is solid and y + 1 is air. Fade out uncertain crossings
    // instead of wrapping the fractional part of a neighbouring elevation.
    void crossing(int p, int x, int z, double height, double downhill) {
        double f = height - heights[p];
        if (!oneSided(p) || !Double.isFinite(f) || Math.abs(f) >= 1.5) return;
        if (down[p] == far) {
            double slope = height - downhill;
            // The local gradient must predict the observed uphill contour.
            if (!(slope >= 1.0 / 96 && f > 0 && f < 1)
                    || Math.abs(f + (up[p] / 5.0 - .5) * slope - 1) > .15) return;
        }
        double trust = Math.max(0, 1 - 2 * Math.max(0, Math.max(-f, f - 1)));
        trust *= trust * (3 - 2 * trust);
        int base = fraction(p, shoulder(x, z));
        surface[p] = (short) Math.round(base + trust * (Math.max(0, Math.min(1, f)) * 256 - base));
    }

    private boolean full(int p) {
        return up[p] == 0 || (down[p] == far && surface[p] < 0);
    }

    int meadowAt(int p, int x, int z) {
        return full(p) ? 8 : meadow(p, shoulder(x, z));
    }

    int meadow(int p, int width) {
        if (full(p)) return 8;
        int h = heights[p], total = fraction(p, width) * 4, weight = 4;
        int x = p % stride;
        for (int d = -1; d <= 1; d++) {
            int row = p + d * stride;
            if (row < 0 || row >= heights.length) continue;
            for (int q = row - (x > 0 ? 1 : 0); q <= row + (x + 1 < stride ? 1 : 0); q++) {
                if (q == p || heights[q] != h) continue;
                int k = q == row || d == 0 ? 2 : 1;
                total += k * fraction(q, width);
                weight += k;
            }
        }
        return Math.min(8, 1 + total / (weight * 32));
    }

    private int fraction(int p, int width) {
        if (surface[p] >= 0) return surface[p];
        if (down[p] == far || up[p] == 0) return 256;
        // Both distances include this cell. Sample its centre so a shelf of
        // 8*N columns contributes exactly N columns to each of the eight layers.
        int span = up[p] < far ? down[p] + up[p] - 5 : width;
        return Math.min(256, ((2 * down[p] - 5) * 128 + span / 2) / span);
    }

    static int shoulder(int x, int z) {
        return (int) Math.round(130 + 6 * Math.sin(.091 * x + .048 * z)
                + 4 * Math.sin(.071 * z - .053 * x));
    }
}
