package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * 运维预设流水线（不删船）：
 * 开极致 → 开自动休眠 → 休眠停泊 → 开启只读采样。
 */
public final class PhysOpsPreset {

    private PhysOpsPreset() {}

    public static String run(ServerLevel level, ServerPlayer player) {
        StringBuilder sb = new StringBuilder("§b运维预设：");
        if (!PhysicsLoadGovernor.isExtremeMode()) {
            PhysicsLoadGovernor.setExtremeMode(true);
            sb.append("极致开 · ");
        } else {
            sb.append("极致已开 · ");
        }
        if (!ShipQosManager.isAutoSleep()) {
            ShipQosManager.setAutoSleep(true);
            sb.append("自动休眠开 · ");
        } else {
            sb.append("休眠已开 · ");
        }
        int n = ShipQosManager.sleepAllParked(level);
        sb.append("冻闲船").append(n).append(" · ");
        if (!VSPhysicsSoftTuner.isEnabled()) {
            VSPhysicsSoftTuner.setEnabled(true);
            sb.append("软调档开 · ");
        } else {
            sb.append("软调档已开 · ");
        }

        IslandProfiler.observe(level.getServer());
        sb.append("启动 60 秒只读采样，/vsphys profile 查看");
        return sb.toString();
    }
}
