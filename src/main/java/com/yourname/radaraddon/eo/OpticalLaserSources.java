package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** Server-thread only. Exact-source lookup never substitutes a different same-code designator. */
public final class OpticalLaserSources {
    private static final Map<ServerLevel, Map<UUID, OpticalLaserSpot>> WORLDS = new WeakHashMap<>();
    // Age from the last successful measurement, never from a heartbeat or a failed retry.
    public static final int STATION_TTL = 18;
    private static final Map<ServerLevel, Map<UUID, OpticalLaserSpot>> COAST = new WeakHashMap<>();
    private OpticalLaserSources() {}
    private static boolean recent(long now, OpticalLaserSpot spot) {
        return spot != null && now >= spot.tick() && now - spot.tick() <= (spot.station() ? STATION_TTL : 5);
    }
    /** Hold a receipt only for already-released seekers. Never authorize a new shot through an obstruction. */
    static void suspend(ServerLevel level, UUID id) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        OpticalLaserSpot spot = sources == null ? null : sources.remove(id);
        if (spot == null || !spot.station() || !recent(level.getGameTime(), spot)) return;
        Map<UUID, OpticalLaserSpot> memory = COAST.computeIfAbsent(level, unused -> new HashMap<>());
        if (memory.size() >= 1024) memory.values().removeIf(s -> !recent(level.getGameTime(), s));
        if (memory.size() < 1024) memory.put(id, spot);
    }
    static OpticalLaserSpot memory(ServerLevel level, UUID id) {
        Map<UUID, OpticalLaserSpot> memory = COAST.get(level);
        OpticalLaserSpot spot = memory == null ? null : memory.get(id);
        return recent(level.getGameTime(), spot) ? spot : null;
    }
    /** A temporary handoff needs the same physical ship and target, in addition to the player's channel.
     * An explicit shutdown removes the receipt, so another pod cannot revive an extinguished beam. */
    static OpticalLaserSpot replacement(ServerLevel level, OpticalLaserSpot last) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        if (sources == null || last == null || last.operator() == null || last.ownerShip() == 0) return null;
        OpticalLaserSpot candidate = null;
        for (OpticalLaserSpot s : sources.values()) {
            if (!s.station() || s.ownerShip() != last.ownerShip() || !last.operator().equals(s.operator())
                    || !matches(s, last.code(), last.group()) || !recent(level.getGameTime(), s)
                    || last.point().distanceToSqr(s.point()) > OpticalTuning.SAME_SPOT_TOLERANCE_SQ) continue;
            if (candidate != null) return null;
            candidate = s;
        }
        return candidate;
    }
    public static void publish(ServerLevel level, OpticalLaserSpot spot) {
        if (spot == null || spot.sourceId() == null || spot.target() == null || spot.code() < 1 || spot.code() > 9999) return;
        Map<UUID, OpticalLaserSpot> sources = WORLDS.computeIfAbsent(level, l -> new HashMap<>());
        if (spot.station() && COAST.containsKey(level)) COAST.get(level).remove(spot.sourceId());
        if (sources.size() >= 1024) sources.values().removeIf(s -> !recent(level.getGameTime(), s));
        if (sources.size() >= 1024 && !sources.containsKey(spot.sourceId())) return;
        sources.put(spot.sourceId(), spot);
        if (spot.station()) LaserLockLedger.status(level, spot.operator(), spot.sourceId(), spot.code(), spot.group(), true, spot.point(), "");
    }
    public static OpticalLaserSpot get(ServerLevel level, UUID source, int code) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        OpticalLaserSpot spot = sources == null ? null : sources.get(source);
        long now = level.getGameTime();
        return recent(now, spot) && spot.code() == code ? spot : null;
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
        return sources.values().stream().filter(s -> s.station() && recent(now, s)).limit(64).toList();
    }
    /** The one matching rule for every laser consumer: same code and same cooperation group. */
    public static boolean matches(OpticalLaserSpot spot, int code, int group) {
        return spot != null && spot.code() == code && spot.group() == group;
    }
    public static void remove(ServerLevel level, UUID source) {
        Map<UUID, OpticalLaserSpot> sources = WORLDS.get(level);
        if (sources != null) sources.remove(source);
        Map<UUID, OpticalLaserSpot> memory = COAST.get(level);
        if (memory != null) memory.remove(source);
    }
    public static void clear(ServerLevel level) { WORLDS.remove(level); COAST.remove(level); LaserLockLedger.clear(level); }
}
