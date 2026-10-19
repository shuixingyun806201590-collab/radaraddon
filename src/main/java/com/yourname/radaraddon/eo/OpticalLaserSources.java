package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** Server-thread only. Exact-source lookup never substitutes a different same-code designator. */
public final class OpticalLaserSources {
    private static final Map<ServerLevel, Map<UUID, OpticalLaserSpot>> WORLDS = new WeakHashMap<>();
    private OpticalLaserSources() {}
    public static void publish(ServerLevel level, OpticalLaserSpot spot) {
        if (spot == null || spot.sourceId() == null || spot.target() == null || spot.code() < 1 || spot.code() > 9999) return;
        Map<UUID, OpticalLaserSpot> sources = WORLDS.computeIfAbsent(level, l -> new HashMap<>());
        sources.values().removeIf(s -> level.getGameTime() - s.tick() > 5 || level.getGameTime() < s.tick());
        if (sources.size() < 1024 || sources.containsKey(spot.sourceId())) sources.put(spot.sourceId(), spot);
    }
    public static OpticalLaserSpot get(ServerLevel level, UUID source, int code) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        OpticalLaserSpot spot = sources == null ? null : sources.get(source);
        long now = level.getGameTime();
        return spot != null && spot.code() == code && now >= spot.tick() && now - spot.tick() <= 5 ? spot : null;
    }
    public static List<OpticalLaserSpot> available(ServerLevel level, int code, int group) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        if (sources == null) return List.of();
        return sources.values().stream().filter(s -> s.group() == group && get(level,s.sourceId(),code) != null)
                .sorted(Comparator.comparing(s -> s.sourceId().toString())).limit(32).toList();
    }
    /** Live EO station spots (pods / wingman stations), any code; legacy laser consumers read pods only through this. */
    public static List<OpticalLaserSpot> liveStations(ServerLevel level) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        if (sources == null) return List.of();
        long now = level.getGameTime();
        return sources.values().stream().filter(s -> s.station() && now >= s.tick() && now - s.tick() <= 5).limit(64).toList();
    }
    /** The one matching rule for every laser consumer: same code and same cooperation group. */
    public static boolean matches(OpticalLaserSpot spot, int code, int group) {
        return spot != null && spot.code() == code && spot.group() == group;
    }
    public static void remove(ServerLevel level, UUID source) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        if (sources != null) sources.remove(source);
    }
    public static void clear(ServerLevel level) { WORLDS.remove(level); }
}
