package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;

/** The exact inputs to the cloud vertex writer. Horizontal coordinates depend only on the two radii. */
final class DhGroundCloudRows {
    private final float[] heights;
    private final float[] alphas;
    private double inner = Double.NaN;
    private double reach;

    DhGroundCloudRows(int rows) {
        heights = new float[rows];
        alphas = new float[rows];
    }

    boolean matches(double inner, double reach, float[] heights, float[] alphas) {
        return this.inner == inner && this.reach == reach
            && Arrays.equals(this.heights, heights) && Arrays.equals(this.alphas, alphas);
    }

    void set(double inner, double reach, float[] heights, float[] alphas) {
        this.inner = inner;
        this.reach = reach;
        System.arraycopy(heights, 0, this.heights, 0, this.heights.length);
        System.arraycopy(alphas, 0, this.alphas, 0, this.alphas.length);
    }

    void clear() {
        inner = Double.NaN;
    }
}
