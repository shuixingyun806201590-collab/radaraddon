package com.yourname.radaraddon.cannon;

import net.minecraft.core.BlockPos;

/**
 * 现代炮镜 GPS-LOS 每玩家状态。独立顶层类，禁止塞进 EventBus / Ops 内部类。
 */
public final class CannonScopeGpsHold {

    public BlockPos mount;
    public float sightYaw;
    public float sightPitch;
    public float superElev;
    public double tankRange;
    public boolean hasSight;

    public CannonScopeGpsHold() {}
}
