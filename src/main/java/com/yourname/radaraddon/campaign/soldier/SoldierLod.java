package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 render cost (client spark 11-06: soldiers 5 % of the render thread): level of detail by distance from the camera.
 * Level 0 (under NEAR) draws every quad; farther levels drop quads whose longest edge is under EDGE[level] - about a pixel and a
 * half at that distance (1080 lines, 70 degree view: a block is ~880/d pixels); past MAX nothing is drawn (vanilla stops a body
 * this size at about 67 blocks anyway). Pure Java, top-level.
 */
public final class SoldierLod {
    public static final double NEAR = 20, MID = 40, MAX = 96;
    /** Shortest longest-edge kept per level (blocks). */
    public static final float[] EDGE = {0f, 0.06f, 0.12f};

    private SoldierLod() {}

    /** Level for a squared camera distance. */
    public static int level(double distSqr) {
        return distSqr < NEAR * NEAR ? 0 : distSqr < MID * MID ? 1 : 2;
    }

    public static boolean drawn(double distSqr) {
        return distSqr <= MAX * MAX;
    }
}
