package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 当前占用吊舱的玩家（防进镜挖方块/交互）。EO-R1 删除了"吊舱照射的船"登记表：吊舱发射一律在发射作用域里
 * 绑定（PendingPgBind / LaserSpotGuidance），附近雷达偷锁不再读吊舱。
 */
public final class LaserPodRegistry {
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

}
