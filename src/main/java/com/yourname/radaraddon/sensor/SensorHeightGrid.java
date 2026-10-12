package com.yourname.radaraddon.sensor;

/**
 * 8m terrain columns around a 32m-quantized origin. 0 = unknown (not vacuum).
 */
public final class SensorHeightGrid {
    public static final int CELL = 8;
    public final int originCx, originCz;
    public final int half;
    public final int seaLevel;
    public final short[] h;

    public SensorHeightGrid(int originCx, int originCz, int half, int seaLevel, short[] h) {
        this.originCx = originCx;
        this.originCz = originCz;
        this.half = Math.max(1, half);
        this.seaLevel = seaLevel;
        int side = this.half * 2 + 1;
        int n = side * side;
        this.h = h != null && h.length >= n ? h : new short[n];
    }

    public static SensorHeightGrid empty(int sea) {
        return new SensorHeightGrid(0, 0, 1, sea, new short[9]);
    }

    public int side() {
        return half * 2 + 1;
    }

    /** {@link Integer#MIN_VALUE} if the column was never sampled. */
    public int heightOrUnknown(double x, double z) {
        int cx = SensorMath.floorDiv((int) Math.floor(x), CELL) - originCx + half;
        int cz = SensorMath.floorDiv((int) Math.floor(z), CELL) - originCz + half;
        int side = side();
        if (cx < 0 || cz < 0 || cx >= side || cz >= side) return Integer.MIN_VALUE;
        int v = h[cz * side + cx] & 0xFFFF;
        if (v == 0) return Integer.MIN_VALUE;
        return v - 1;
    }

    public boolean known(double x, double z) {
        return heightOrUnknown(x, z) != Integer.MIN_VALUE;
    }
}
