package com.yourname.radaraddon.airstrike;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 全局飞行中队注册表——维度隔离
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/SquadronRegistry.java
 */
public class SquadronRegistry {

    private static final Map<ResourceKey<Level>, Map<UUID, Squadron>> REGISTRY = new ConcurrentHashMap<>();

    public static void register(ServerLevel level, Squadron squadron) {
        REGISTRY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(squadron.id, squadron);
    }

    public static void unregister(ServerLevel level, UUID squadronId) {
        Map<UUID, Squadron> map = REGISTRY.get(level.dimension());
        if (map != null) map.remove(squadronId);
    }

    public static Squadron get(ServerLevel level, UUID squadronId) {
        Map<UUID, Squadron> map = REGISTRY.get(level.dimension());
        return map != null ? map.get(squadronId) : null;
    }

    public static Collection<Squadron> getAll(ServerLevel level) {
        Map<UUID, Squadron> map = REGISTRY.get(level.dimension());
        return map != null ? Collections.unmodifiableCollection(map.values()) : Collections.emptyList();
    }

    // ── 查询 ──

    public static Squadron getByRunway(ServerLevel level, net.minecraft.core.BlockPos runwayPos) {
        for (Squadron s : getAll(level)) {
            if (s.runwayPos.equals(runwayPos)) return s;
        }
        return null;
    }

    /**
     * 是否有中队正在占用跑道（起飞/降落中）
     */
    public static boolean isRunwayBlocked(ServerLevel level) {
        for (Squadron s : getAll(level)) {
            if (s.state == Squadron.State.TAKING_OFF || s.state == Squadron.State.LANDING) return true;
        }
        return false;
    }

    // ── 清理 ──

    public static void onRunwayDestroyed(ServerLevel level, net.minecraft.core.BlockPos runwayPos) {
        Squadron sq = getByRunway(level, runwayPos);
        if (sq != null) sq.state = Squadron.State.LOST;
    }

    public static void cleanupLost(ServerLevel level) {
        Map<UUID, Squadron> map = REGISTRY.get(level.dimension());
        if (map != null) map.values().removeIf(s -> s.state == Squadron.State.LOST);
    }
}
