package com.yourname.radaraddon.dhground.client.cloud;

import java.util.Arrays;

/**
 * Two rolling, world-anchored lattices. The render thread samples eight sites in
 * each ring per simulation tick. A site is the centre and four short transects.
 * Missing data fades away instead of lowering hills to a fictional sea level.
 */
abstract class CloudTerrainGrid {
    static final int SIDE = 8, CELLS = SIDE * SIDE, NEAR = 40, FAR = 384;
    static final int UNKNOWN = Integer.MIN_VALUE;
    private static final int SITES = 2 * CELLS, UPDATE = 8;
    private final int[] keyX = new int[SITES], keyZ = new int[SITES];
    private final float[] current = new float[4 * SITES], target = new float[4 * SITES];
    final float[] packed = new float[4 * SITES];
    private long lastTick;
    private int batch, nx, nz, fx, fz;
    private boolean started, active;

    CloudTerrainGrid() { clear(); }

    /** Solid (or water) top face, with bit 0 indicating water. No allocating tuples. */
    static int column(int height, boolean water) { return height * 2 + (water ? 1 : 0); }
    abstract int surface(int x, int z, boolean far);
    boolean farEnabled() { return true; }

    final void clear() {
        started = active = false;
        batch = 0;
        Arrays.fill(keyX, Integer.MIN_VALUE);
        Arrays.fill(packed, 0);
    }

    private static int origin(double axis, int step) {
        return ((int)Math.floor(axis / step) - 3) * step;
    }

    final float shiftX(double x, boolean far) { return (float)((x - (far ? fx : nx)) / (far ? FAR : NEAR)); }
    final float shiftZ(double z, boolean far) { return (float)((z - (far ? fz : nz)) / (far ? FAR : NEAR)); }

    static float morning(long dayTime, double partial) {
        // Local day time: sunrise at 0. Keep the night-to-morning transition continuous across midnight.
        double t = Math.floorMod(dayTime, 24000L) + partial;
        double f = Math.max(0, 1 - Math.min(t, 24000 - t) / 3900);
        return (float)(f * f * (3 - 2 * f));
    }

    final boolean advance(double x, double z, long tick) {
        if (started && tick == lastTick) return active;
        started = true;
        lastTick = tick;
        nx = origin(x, NEAR); nz = origin(z, NEAR);
        fx = origin(x, FAR); fz = origin(z, FAR);
        active = packRing(false, nx, nz, NEAR);
        active |= packRing(true, fx, fz, FAR);
        batch = (batch + 1) & (UPDATE - 1);
        return active;
    }

    private boolean packRing(boolean far, int ox, int oz, int step) {
        int ring = far ? CELLS : 0;
        boolean available = !far || farEnabled(), present = false;
        for (int j = 0; j < SIDE; ++j) for (int i = 0; i < SIDE; ++i) {
            int gx = ox / step + i, gz = oz / step + j;
            int slot = ring + (gx & 7) + (gz & 7) * SIDE;
            int dst = (ring + j * SIDE + i) * 4, src = slot * 4;
            if (keyX[slot] != gx || keyZ[slot] != gz) {
                keyX[slot] = gx; keyZ[slot] = gz;
                Arrays.fill(current, src, src + 4, 0);
                Arrays.fill(target, src, src + 4, 0);
            }
            // Interleave sites along both axes. Every world site has one update in eight ticks.
            if (!available) target[src + 3] = 0;
            else if (((gx + gz * 3) & (UPDATE - 1)) == batch)
                refresh(gx * step, gz * step, far, src);
            float alpha = current[src + 3];
            if (target[src + 3] > 0) {
                for (int k = src; k < src + 3; ++k)
                    current[k] += (target[k] - current[k]) * (alpha == 0 ? 1 : .18f);
                alpha = Math.min(1, alpha + .125f);
            } else alpha = Math.max(0, alpha - .125f);
            current[src + 3] = alpha;
            // Premultiply before filtering. A missing corner must change confidence only.
            for (int k = 0; k < 3; ++k) packed[dst + k] = current[src + k] * alpha;
            packed[dst + 3] = alpha;
            present |= alpha > 0;
        }
        return present;
    }

    private void refresh(int x, int z, boolean far, int at) {
        int centre = surface(x, z, far);
        if (centre == UNKNOWN) { target[at + 3] = 0; return; }
        int span = far ? 128 : 14;
        int west = tap(x - span, z, far, centre), east = tap(x + span, z, far, centre);
        int north = tap(x, z - span, far, centre), south = tap(x, z + span, far, centre);
        int h = centre >> 1;
        float water = ((centre & 1) * 4 + (west & 1) + (east & 1) + (north & 1) + (south & 1)) * .125f;
        float relief = h - .25f * ((west >> 1) + (east >> 1) + (north >> 1) + (south >> 1));
        // The low air arrives from +X, +Z. Rising terrain and crests lift air;
        // hollows and lee slopes retain denser cool air overnight.
        float slope = ((west >> 1) - (east >> 1) + .30f * ((north >> 1) - (south >> 1))) / (2 * span);
        float lift = slope * (far ? 2.6f : 1.15f) + relief / (far ? 65f : 16f);
        target[at] = h;
        target[at + 1] = water;
        target[at + 2] = Math.max(-1, Math.min(1, lift));
        target[at + 3] = 1;
    }

    private int tap(int x, int z, boolean far, int fallback) {
        int value = surface(x, z, far);
        return value == UNKNOWN ? fallback : value;
    }
}
