package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 激光吊舱当前照射/锁定的 VS 舰，供导弹出膛交接。 */
public final class LaserPodRegistry {
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> PAINT =
            new ConcurrentHashMap<>();
    /** 当前占用吊舱的玩家 → 吊舱位置（防进镜挖方块） */
    private static final Map<java.util.UUID, BlockPos> OPERATORS = new ConcurrentHashMap<>();

    private LaserPodRegistry() {}

    public static void setOperator(java.util.UUID player, BlockPos pod) {
        if (player == null) return;
        if (pod == null) OPERATORS.remove(player);
        else OPERATORS.put(player, pod.immutable());
    }

    public static boolean isOperating(java.util.UUID player) {
        return player != null && OPERATORS.containsKey(player);
    }

    public static void clearOperator(java.util.UUID player) {
        if (player != null) OPERATORS.remove(player);
    }

    public static void clearOperatorForPod(BlockPos pod) {
        if (pod == null) return;
        OPERATORS.entrySet().removeIf(e -> pod.equals(e.getValue()));
    }

    public static void register(ServerLevel level, BlockPos pos, long shipId) {
        if (shipId == 0L) {
            unregister(level, pos);
            return;
        }
        PAINT.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(pos.immutable(), shipId);
    }

    public static void unregister(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Long> map = PAINT.get(level.dimension());
        if (map != null) map.remove(pos);
    }

    public static Map<BlockPos, Long> getPainted(ServerLevel level) {
        return PAINT.getOrDefault(level.dimension(), Collections.emptyMap());
    }
}
