package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火控/机载/声纳等「照射/锁定」登记。
 * <p>
 * {@link #getTrackingRadars} 仍返回每位雷达的<strong>主锁</strong>（武器分配兼容）。
 * 机载多锁通过 {@link #syncLocks} / {@link #addLock} 写入全量集合，
 * {@link #isShipIlluminated} / {@link #getIlluminators} 走反查索引（O(1)）。
 */
public class RadarRegistry {
    /** 主锁：pos → shipId（兼容旧调用） */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> PRIMARY = new ConcurrentHashMap<>();
    /** 全量锁：pos → shipIds */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Set<Long>>> LOCKS = new ConcurrentHashMap<>();
    /** 反查：shipId → 照射雷达 pos */
    private static final Map<ResourceKey<Level>, Map<Long, Set<BlockPos>>> BY_SHIP = new ConcurrentHashMap<>();

    public static void registerTracking(ServerLevel level, BlockPos pos, long shipId) {
        if (level == null || pos == null || shipId == 0L) return;
        BlockPos key = pos.immutable();
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, Long> prim = PRIMARY.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Map<BlockPos, Set<Long>> locks = LOCKS.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());

        Long oldPrimary = prim.put(key, shipId);
        Set<Long> set = locks.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
        // 单锁设备（火控 STT）：register 覆盖主锁时清掉旧 ID，避免幽灵照射
        if (oldPrimary != null && oldPrimary != shipId && set.size() <= 1) {
            set.remove(oldPrimary);
            removeFromByShip(byShip, oldPrimary, key);
        }
        set.add(shipId);
        byShip.computeIfAbsent(shipId, k -> ConcurrentHashMap.newKeySet()).add(key);
    }

    /** 机载等多锁：整表同步；primary 为武器主目标（通常最近）。 */
    public static void syncLocks(ServerLevel level, BlockPos pos, List<Long> shipIds, long primary) {
        if (level == null || pos == null) return;
        BlockPos key = pos.immutable();
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, Long> prim = PRIMARY.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Map<BlockPos, Set<Long>> locks = LOCKS.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());

        Set<Long> old = locks.getOrDefault(key, Collections.emptySet());
        for (Long id : old) {
            if (id != null) removeFromByShip(byShip, id, key);
        }
        locks.remove(key);
        prim.remove(key);

        if (shipIds == null || shipIds.isEmpty()) return;

        Set<Long> next = ConcurrentHashMap.newKeySet();
        for (Long id : shipIds) {
            if (id == null || id == 0L) continue;
            next.add(id);
            byShip.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet()).add(key);
        }
        if (next.isEmpty()) return;
        locks.put(key, next);
        long p = primary != 0L && next.contains(primary) ? primary : next.iterator().next();
        prim.put(key, p);
    }

    public static void addLock(ServerLevel level, BlockPos pos, long shipId) {
        if (level == null || pos == null || shipId == 0L) return;
        BlockPos key = pos.immutable();
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, Long> prim = PRIMARY.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Map<BlockPos, Set<Long>> locks = LOCKS.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Set<Long> set = locks.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
        set.add(shipId);
        byShip.computeIfAbsent(shipId, k -> ConcurrentHashMap.newKeySet()).add(key);
        prim.putIfAbsent(key, shipId);
    }

    public static void removeLock(ServerLevel level, BlockPos pos, long shipId) {
        if (level == null || pos == null || shipId == 0L) return;
        BlockPos key = pos.immutable();
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, Set<Long>> locks = LOCKS.get(dim);
        Map<BlockPos, Long> prim = PRIMARY.get(dim);
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.get(dim);
        if (locks != null) {
            Set<Long> set = locks.get(key);
            if (set != null) {
                set.remove(shipId);
                if (set.isEmpty()) locks.remove(key);
            }
        }
        if (byShip != null) removeFromByShip(byShip, shipId, key);
        if (prim != null) {
            Long p = prim.get(key);
            if (p != null && p == shipId) {
                Set<Long> remain = locks != null ? locks.get(key) : null;
                if (remain == null || remain.isEmpty()) prim.remove(key);
                else prim.put(key, remain.iterator().next());
            }
        }
    }

    public static void setPrimary(ServerLevel level, BlockPos pos, long shipId) {
        if (level == null || pos == null || shipId == 0L) return;
        BlockPos key = pos.immutable();
        Map<BlockPos, Set<Long>> locks = LOCKS.get(level.dimension());
        if (locks == null) return;
        Set<Long> set = locks.get(key);
        if (set == null || !set.contains(shipId)) return;
        PRIMARY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(key, shipId);
    }

    public static void unregisterTracking(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        BlockPos key = pos.immutable();
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, Long> prim = PRIMARY.get(dim);
        Map<BlockPos, Set<Long>> locks = LOCKS.get(dim);
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.get(dim);
        if (prim != null) prim.remove(key);
        if (locks != null) {
            Set<Long> old = locks.remove(key);
            if (old != null && byShip != null) {
                for (Long id : old) removeFromByShip(byShip, id, key);
            }
        }
    }

    /** 兼容：主锁表（每位雷达一个 ID）。 */
    public static Map<BlockPos, Long> getTrackingRadars(ServerLevel level) {
        return PRIMARY.getOrDefault(level.dimension(), Collections.emptyMap());
    }

    public static Set<Long> getLocksAt(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Set<Long>> locks = LOCKS.get(level.dimension());
        if (locks == null) return Collections.emptySet();
        Set<Long> set = locks.get(pos.immutable());
        return set == null ? Collections.emptySet() : Collections.unmodifiableSet(set);
    }

    public static boolean isShipIlluminated(ServerLevel level, long shipId) {
        if (shipId == 0L) return false;
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.get(level.dimension());
        if (byShip == null) return false;
        Set<BlockPos> set = byShip.get(shipId);
        return set != null && !set.isEmpty();
    }

    public static Set<BlockPos> getIlluminators(ServerLevel level, long shipId) {
        if (shipId == 0L) return Collections.emptySet();
        Map<Long, Set<BlockPos>> byShip = BY_SHIP.get(level.dimension());
        if (byShip == null) return Collections.emptySet();
        Set<BlockPos> set = byShip.get(shipId);
        if (set == null || set.isEmpty()) return Collections.emptySet();
        return Collections.unmodifiableSet(new LinkedHashSet<>(set));
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        PRIMARY.remove(dim);
        LOCKS.remove(dim);
        BY_SHIP.remove(dim);
    }

    private static void removeFromByShip(Map<Long, Set<BlockPos>> byShip, long shipId, BlockPos key) {
        Set<BlockPos> set = byShip.get(shipId);
        if (set == null) return;
        set.remove(key);
        if (set.isEmpty()) byShip.remove(shipId);
    }
}
