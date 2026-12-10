package com.yourname.radaraddon.dhground;

/** Main-thread resolved material; the worker only applies its already captured biome tint. */
public record DhGroundObjectMaterial(int kind, int rgb, int tint, String state) {
    public static final int NONE = 0, GRASS = 1, FOLIAGE = 2, WATER = 3, FIXED = 4;
    public DhGroundObjectMaterial(int kind, int rgb, int tint) { this(kind, rgb, tint, ""); }
}
