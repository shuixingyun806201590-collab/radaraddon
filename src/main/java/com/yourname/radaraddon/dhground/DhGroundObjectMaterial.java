package com.yourname.radaraddon.dhground;

/** Main-thread resolved material; workers carry an already captured RGB or exact climate colormap descriptor. */
public record DhGroundObjectMaterial(int kind, int rgb, int tint, String state) {
    public static final int NONE = 0, GRASS = 1, FOLIAGE = 2, WATER = 3, FIXED = 4;
    public static final int CLIMATE_GRASS = 5, CLIMATE_FOLIAGE = 6, CLIMATE_DARK_FOREST = 7;
    public DhGroundObjectMaterial(int kind, int rgb, int tint) { this(kind, rgb, tint, ""); }
}
