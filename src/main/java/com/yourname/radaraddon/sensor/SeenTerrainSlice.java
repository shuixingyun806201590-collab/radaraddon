package com.yourname.radaraddon.sensor;

import java.util.Arrays;

/**
 * Immutable sparse height samples for one kernel snapshot.
 * Missing keys are never-seen: callers treat them as sea / no occluder.
 */
public final class SeenTerrainSlice {
    public static final SeenTerrainSlice EMPTY = new SeenTerrainSlice(new long[0], new short[0]);

    private final long[] keys;
    private final short[] h;

    public SeenTerrainSlice(long[] keys, short[] h) {
        this.keys = keys != null ? keys : new long[0];
        this.h = h != null && h.length == this.keys.length ? h : new short[this.keys.length];
    }

    public int heightOrUnknown(double x, double z) {
        if (keys.length == 0) return Integer.MIN_VALUE;
        int cx = SensorMath.floorDiv((int) Math.floor(x), SensorHeightGrid.CELL);
        int cz = SensorMath.floorDiv((int) Math.floor(z), SensorHeightGrid.CELL);
        long key = pack(cx, cz);
        int i = Arrays.binarySearch(keys, key);
        if (i < 0) return Integer.MIN_VALUE;
        int v = h[i] & 0xFFFF;
        if (v == 0) return Integer.MIN_VALUE;
        return v - 1;
    }

    public static long pack(int cx, int cz) {
        return (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
    }

    public int size() {
        return keys.length;
    }
}
