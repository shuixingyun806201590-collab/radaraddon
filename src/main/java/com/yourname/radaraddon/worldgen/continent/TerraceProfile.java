package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

/** Two bounded chamfer distance fields in fifths of a block. Propagate along
 * the same elevation only. Unlike radial probes this cannot miss a corner
 * between two sample directions. No allocations or world reads per pass. */
final class TerraceProfile {
    static final int RADIUS = 7, STRIDE = 16 + 2 * RADIUS;
    static final int FIELD = 16;
    // A border column has 16 neighbours on either side. Reserve one for smoothing.
    static final int RANGE = FIELD - 1;
    private final short far;
    final int stride;
    final int[] heights;
    private final short[] down, up, surface;

    TerraceProfile() { this(RADIUS); }

    TerraceProfile(int radius) {
        stride = 16 + radius * 2;
        far = (short) (radius == FIELD ? RANGE * 5 : 40);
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

    // OCEAN_FLOOR reports the solid block index, not the first air block.
    // The density crossing is measured upwards from the base of this block.
    void crossing(int p, double height) {
        double f = height - heights[p];
        if (f >= 0 && f <= 1) surface[p] = (short) Math.round(256 * f);
    }

    private boolean same(int p, int q) {
        return heights[q] == heights[p] && surface[q] == surface[p];
    }

    int meadowAt(int p) {
        if (up[p] == 0) return 8;
        if (surface[p] >= 0) {
            // The density lattice is already continuous. A truly level plain
            // must stay full even when its constant crossing is fractional.
            if (same(p, p - 1) && same(p, p + 1) && same(p, p - stride) && same(p, p + stride)) return 8;
            return densityLayers(p);
        }
        if (down[p] == far) return 8;
        int h = heights[p], total = 0, weight = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int q = p + dz * stride + dx;
            if (heights[q] != h) continue;
            int k = (2 - Math.abs(dx)) * (2 - Math.abs(dz));
            total += k * fraction(q);
            weight += k;
        }
        return Math.min(8, 1 + total / (weight * 32));
    }

    private int densityLayers(int p) {
        return Math.max(1, (surface[p] + 31) / 32);
    }

    private int fraction(int p) {
        if (up[p] == 0 || down[p] == far) return 256;
        // Both directions include the centre. Saturate the span as well
        // as the distances, including when the uphill edge leaves range.
        int span = Math.min(far, down[p] + up[p] - 5);
        return Math.min(256, ((2 * down[p] - 5) * 128 + span / 2) / span);
    }

    // The flood can reach the edge of the window. Path eligibility may
    // consult only this column and its immediate neighbours, never a
    // second full distance field centred on a remote bank.
    boolean bank(int p) {
        return up[p] != 0 && (surface[p] < 0 || densityLayers(p) < 8);
    }

    int shoreLayers(int p, int distance) {
        if (distance <= 0 || distance >= RANGE) return 8;
        // Use exactly the land profile, closing the water film gradually
        // before a path to open water can leave the guaranteed halo.
        return Math.max(meadowAt(p), 8 - (RANGE - distance));
    }
}
