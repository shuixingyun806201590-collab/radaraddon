package com.yourname.radaraddon;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 声学暴露：主动声纳抬高本舰被发现权重，并记录船体尺寸供亮度曲线使用。
 */
public final class AcousticExposureRegistry {

    private static final Map<ResourceKey<Level>, Map<Long, AcousticExposure>> REGISTRY = new ConcurrentHashMap<>();
    private static final int EXPIRE_TICKS = 40;

    /** 无声纳/过期：安静本底 */
    public static final float DEFAULT_EXPOSURE = 0.22f;

    private AcousticExposureRegistry() {}

    public static void set(ServerLevel level, long shipId, float exposure) {
        set(level, shipId, exposure, false, 0f);
    }

    public static void set(ServerLevel level, long shipId, float exposure, boolean active, float sizeMetric) {
        if (shipId <= 0 || level == null) return;
        REGISTRY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(shipId, new AcousticExposure(
                        Math.max(0f, Math.min(1f, exposure)),
                        active,
                        Math.max(0f, sizeMetric),
                        level.getGameTime()));
    }

    public static void clear(ServerLevel level, long shipId) {
        Map<Long, AcousticExposure> map = REGISTRY.get(level.dimension());
        if (map != null) map.remove(shipId);
    }

    /** 默认安静本底；无记录返回 {@link #DEFAULT_EXPOSURE} */
    public static float get(ServerLevel level, long shipId) {
        AcousticExposure e = getEntry(level, shipId);
        return e != null ? e.exposure() : DEFAULT_EXPOSURE;
    }

    public static AcousticExposure getEntry(ServerLevel level, long shipId) {
        Map<Long, AcousticExposure> map = REGISTRY.get(level.dimension());
        if (map == null) return null;
        AcousticExposure e = map.get(shipId);
        if (e == null) return null;
        if (level.getGameTime() - e.tick() > EXPIRE_TICKS) {
            map.remove(shipId);
            return null;
        }
        return e;
    }

    public static boolean isActive(ServerLevel level, long shipId) {
        AcousticExposure e = getEntry(level, shipId);
        return e != null && e.active();
    }

    public static void cleanup(ServerLevel level) {
        Map<Long, AcousticExposure> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        long now = level.getGameTime();
        map.entrySet().removeIf(e -> now - e.getValue().tick() > EXPIRE_TICKS);
    }
}
