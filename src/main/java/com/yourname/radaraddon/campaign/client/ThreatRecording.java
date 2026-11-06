package com.yourname.radaraddon.campaign.client;

import java.util.Arrays;

/**
 * Triangles a {@link ThreatCanvas#recorder} took instead of drawing (user 11-06 spark: the siege HUD rebuilt the same geometry every
 * frame): per vertex its GUI position before the pose and its colour (ARGB); three vertices a triangle. Drawn by
 * {@link ThreatCanvas#replay}. Client only; top-level (render path).
 */
public final class ThreatRecording {
    float[] xy = new float[1024];
    int[] argb = new int[512];
    /** Vertices recorded. */
    int n;

    void add(float x, float y, int c) {
        if (n == argb.length) { argb = Arrays.copyOf(argb, n * 2); xy = Arrays.copyOf(xy, n * 4); }
        xy[2 * n] = x;
        xy[2 * n + 1] = y;
        argb[n++] = c;
    }

    /** Vertices recorded. */
    public int size() { return n; }
}
