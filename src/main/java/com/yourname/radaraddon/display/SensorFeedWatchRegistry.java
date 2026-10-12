package com.yourname.radaraddon.display;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 墙屏观众表：玩家在看着绑定源时登记，传感器推送时定向 syncToPlayer。
 * Key = 维度 + BlockPos，避免跨维撞车。
 */
public final class SensorFeedWatchRegistry {

    private static final long WATCH_TTL_MS = 5000L;
    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, Map<UUID, Long>>> BY_DIM =
            new ConcurrentHashMap<>();

    private SensorFeedWatchRegistry() {}

    public static void watch(ServerPlayer player, BlockPos source) {
        if (player == null || source == null || !(player.level() instanceof ServerLevel sl)) return;
        ConcurrentHashMap<Long, Map<UUID, Long>> dimMap =
                BY_DIM.computeIfAbsent(sl.dimension(), d -> new ConcurrentHashMap<>());
        dimMap.computeIfAbsent(source.asLong(), k -> new ConcurrentHashMap<>())
                .put(player.getUUID(), System.currentTimeMillis());
    }

    /** 玩家是否正在看该传感器（墙屏软键切模式用）。 */
    public static boolean isWatching(ServerPlayer player, BlockPos source) {
        if (player == null || source == null || !(player.level() instanceof ServerLevel sl)) return false;
        ConcurrentHashMap<Long, Map<UUID, Long>> dimMap = BY_DIM.get(sl.dimension());
        if (dimMap == null) return false;
        Map<UUID, Long> map = dimMap.get(source.asLong());
        if (map == null) return false;
        Long t = map.get(player.getUUID());
        if (t == null) return false;
        if (System.currentTimeMillis() - t > WATCH_TTL_MS) {
            map.remove(player.getUUID());
            return false;
        }
        return true;
    }

    /** 是否有人在看该源（未过期）。 */
    public static boolean hasWatchers(ServerLevel level, BlockPos source) {
        if (level == null || source == null) return false;
        ConcurrentHashMap<Long, Map<UUID, Long>> dimMap = BY_DIM.get(level.dimension());
        if (dimMap == null) return false;
        Map<UUID, Long> map = dimMap.get(source.asLong());
        if (map == null || map.isEmpty()) return false;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = map.entrySet().iterator();
        boolean any = false;
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            if (now - e.getValue() > WATCH_TTL_MS) {
                it.remove();
            } else {
                any = true;
            }
        }
        if (map.isEmpty()) dimMap.remove(source.asLong());
        return any;
    }

    /** @deprecated 无维度会跨维撞车；请用 {@link #hasWatchers(ServerLevel, BlockPos)} */
    @Deprecated
    public static boolean hasWatchers(BlockPos source) {
        if (source == null) return false;
        long key = source.asLong();
        long now = System.currentTimeMillis();
        for (ConcurrentHashMap<Long, Map<UUID, Long>> dimMap : BY_DIM.values()) {
            Map<UUID, Long> map = dimMap.get(key);
            if (map == null || map.isEmpty()) continue;
            for (Long t : map.values()) {
                if (now - t <= WATCH_TTL_MS) return true;
            }
        }
        return false;
    }

    public static void forEachWatcher(ServerLevel level, BlockPos source, Consumer<ServerPlayer> action) {
        if (level == null || source == null || action == null) return;
        ConcurrentHashMap<Long, Map<UUID, Long>> dimMap = BY_DIM.get(level.dimension());
        if (dimMap == null) return;
        Map<UUID, Long> map = dimMap.get(source.asLong());
        if (map == null || map.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            if (now - e.getValue() > WATCH_TTL_MS) {
                it.remove();
                continue;
            }
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null || p.level() != level) {
                it.remove();
                continue;
            }
            action.accept(p);
        }
        if (map.isEmpty()) dimMap.remove(source.asLong());
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_DIM.remove(dim);
    }

    public static void clearAll() {
        BY_DIM.clear();
    }
}
