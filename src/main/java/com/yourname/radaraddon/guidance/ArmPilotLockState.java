package com.yourname.radaraddon.guidance;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 飞行员反辐射导引头（挂架）锁定状态，随玩家存内存。
 * 顶层类：HUD 轮询包与发射包都会走到，禁止做成 {@code ArmPilotLock} 的内部类。
 */
public final class ArmPilotLockState {
    BlockPos radar;
    BlockPos rack;
    @Nullable BlockPos emitter;
    long ship;
    int kind;
    int memory;
    @Nullable Vec3 lastDir, lastPoint;
    long seenAt, relockedUntil;
    int limit;
    final java.util.LinkedHashMap<BlockPos,ArmBearing> bearings = new java.util.LinkedHashMap<>();
    /** 足够早但减法不溢出 */
    long lastPoll = Long.MIN_VALUE / 4;
    long lastSwitch = Long.MIN_VALUE / 4;

    @Nullable
    public BlockPos emitter() {
        return emitter;
    }

    public long ship() {
        return ship;
    }
}
