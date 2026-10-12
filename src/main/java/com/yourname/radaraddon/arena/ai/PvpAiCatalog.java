package com.yourname.radaraddon.arena.ai;

import java.util.List;

/**
 * Native PVP AI schematic keys (no TAOV).
 */
public final class PvpAiCatalog {

    public static final String SURFACE_CHASER = "radaraddon-surface_chaser";
    public static final String AIR_SKIRMISHER = "radaraddon-air_skirmisher";

    public static final List<String> ALL = List.of(SURFACE_CHASER, AIR_SKIRMISHER);

    private PvpAiCatalog() {}

    public static boolean isNative(String key) {
        return key != null && key.startsWith("radaraddon-");
    }

    public static boolean isAir(String key) {
        return AIR_SKIRMISHER.equals(key) || (key != null && key.contains("air"));
    }

    public static String displayName(String key) {
        if (SURFACE_CHASER.equals(key)) return "水面追击艇";
        if (AIR_SKIRMISHER.equals(key)) return "空中骚扰机";
        return key == null ? "?" : key;
    }
}
