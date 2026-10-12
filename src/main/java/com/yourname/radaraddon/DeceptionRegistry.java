package com.yourname.radaraddon;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DeceptionRegistry {
    private static final Map<ResourceKey<Level>, Map<Long, DecoyInfo>> REGISTRY = new ConcurrentHashMap<>();

    public record DecoyInfo(List<Long> decoyVirtualIds, long expireTick) {}

    public static void register(ServerLevel level, long shipId, List<Long> decoyIds, int durationTicks) {
        REGISTRY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(shipId, new DecoyInfo(decoyIds, level.getGameTime() + durationTicks));
    }

    public static void unregister(ServerLevel level, long shipId) {
        Map<Long, DecoyInfo> map = REGISTRY.get(level.dimension());
        if (map != null) map.remove(shipId);
    }

    public static List<Long> getDecoyIds(ServerLevel level, long shipId) {
        Map<Long, DecoyInfo> map = REGISTRY.get(level.dimension());
        if (map == null) return Collections.emptyList();
        DecoyInfo info = map.get(shipId);
        if (info == null) return Collections.emptyList();
        if (level.getGameTime() > info.expireTick()) {
            map.remove(shipId);
            return Collections.emptyList();
        }
        return info.decoyVirtualIds();
    }

    public static void cleanup(ServerLevel level) {
        Map<Long, DecoyInfo> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        long now = level.getGameTime();
        map.entrySet().removeIf(e -> now > e.getValue().expireTick());
    }
}