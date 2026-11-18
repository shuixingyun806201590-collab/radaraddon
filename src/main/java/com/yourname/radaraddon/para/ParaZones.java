package com.yourname.radaraddon.para;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PA-2 (card 3.1, D-A5): drop zones set by command - a world point and a radius per dimension, memory only (cleared when the
 * server stops; {@code /radar_para status} says so). Server thread. Top-level.
 */
public final class ParaZones {
    private ParaZones() {}

    public static final double R_MIN = 16, R_MAX = 256, R_DEFAULT = 48;

    private static final Map<ResourceKey<Level>, List<ParaZone>> ZONES = new LinkedHashMap<>();

    public static ParaZone set(ResourceKey<Level> dim, double x, double z, double r) {
        double rr = Math.max(R_MIN, Math.min(R_MAX, Double.isFinite(r) ? r : R_DEFAULT));
        ParaZone zone = new ParaZone(x, z, rr);
        ZONES.computeIfAbsent(dim, k -> new ArrayList<>()).add(zone);
        return zone;
    }

    public static int clear(ResourceKey<Level> dim) {
        List<ParaZone> l = ZONES.remove(dim);
        return l == null ? 0 : l.size();
    }

    public static List<ParaZone> in(ResourceKey<Level> dim) {
        List<ParaZone> l = ZONES.get(dim);
        return l == null ? List.of() : List.copyOf(l);
    }

    public static void clearAll() {
        ZONES.clear();
    }
}
