package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ScanExposureRegistry {
    private static final Map<ResourceKey<Level>, Map<Long, ExposureInfo>> REGISTRY = new ConcurrentHashMap<>();
    private static final int EXPIRE_TICKS = 120; // 6秒

    public record ExposureInfo(long tick, BlockPos radarPos) {}

    public static void register(ServerLevel level, long shipId, BlockPos radarPos) {
        REGISTRY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(shipId, new ExposureInfo(level.getGameTime(), radarPos));
    }

    public static ExposureInfo getExposure(ServerLevel level, long shipId) {
        Map<Long, ExposureInfo> map = REGISTRY.get(level.dimension());
        if (map == null) return null;
        ExposureInfo info = map.get(shipId);
        if (info == null) return null;
        if (level.getGameTime() - info.tick() > EXPIRE_TICKS) {
            map.remove(shipId);
            return null;
        }
        return info;
    }

    public static void cleanup(ServerLevel level) {
        Map<Long, ExposureInfo> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        long now = level.getGameTime();
        map.entrySet().removeIf(e -> now - e.getValue().tick() > EXPIRE_TICKS);
    }
}