package com.yourname.radaraddon.vs2;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * TAOV PlayerHelm 位置索引：全图反射扫描降频，中间 tick 只走缓存坐标。
 */
public final class TaovHelmIndex {

    /** 全图扫描间隔（tick） */
    public static final int FULL_SCAN_INTERVAL = 30;

    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, BlockPos>> BY_DIM =
            new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Long> LAST_FULL_SCAN = new ConcurrentHashMap<>();

    private TaovHelmIndex() {}

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        BY_DIM.remove(dim);
        LAST_FULL_SCAN.remove(dim);
    }

    public static boolean shouldFullScan(ServerLevel level) {
        if (level == null) return false;
        long now = level.getGameTime();
        Long last = LAST_FULL_SCAN.get(level.dimension());
        return last == null || now - last >= FULL_SCAN_INTERVAL;
    }

    public static void markFullScan(ServerLevel level) {
        if (level != null) LAST_FULL_SCAN.put(level.dimension(), level.getGameTime());
    }

    public static void register(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        BY_DIM.computeIfAbsent(level.dimension(), d -> new ConcurrentHashMap<>())
                .put(pos.asLong(), pos.immutable());
    }

    public static void unregister(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        ConcurrentHashMap<Long, BlockPos> map = BY_DIM.get(level.dimension());
        if (map != null) map.remove(pos.asLong());
    }

    public static void replaceAll(ServerLevel level, List<BlockPos> positions) {
        if (level == null) return;
        ConcurrentHashMap<Long, BlockPos> map = new ConcurrentHashMap<>();
        if (positions != null) {
            for (BlockPos p : positions) {
                if (p != null) map.put(p.asLong(), p.immutable());
            }
        }
        BY_DIM.put(level.dimension(), map);
        markFullScan(level);
    }

    /** 已知舵机坐标（拷贝）；可能含已卸载块，调用方需校验 BE。 */
    public static List<BlockPos> snapshot(ServerLevel level) {
        if (level == null) return List.of();
        ConcurrentHashMap<Long, BlockPos> map = BY_DIM.get(level.dimension());
        if (map == null || map.isEmpty()) return List.of();
        return new ArrayList<>(map.values());
    }

    /**
     * 对仍存在的舵机 BE 执行动作；返回是否仍是目标类实例时由 caller 判断。
     * 已消失的 pos 从索引摘掉。
     */
    public static void forEachPresent(ServerLevel level, Class<?> helmClass,
                                      BiConsumer<BlockPos, BlockEntity> action) {
        if (level == null || helmClass == null || action == null) return;
        ConcurrentHashMap<Long, BlockPos> map = BY_DIM.get(level.dimension());
        if (map == null || map.isEmpty()) return;
        for (Long key : List.copyOf(map.keySet())) {
            BlockPos pos = map.get(key);
            if (pos == null) {
                map.remove(key);
                continue;
            }
            BlockEntity be = ExistingBlockEntities.get(level, pos);
            if (be == null || !helmClass.isInstance(be)) {
                map.remove(key);
                continue;
            }
            action.accept(pos, be);
        }
    }
}
