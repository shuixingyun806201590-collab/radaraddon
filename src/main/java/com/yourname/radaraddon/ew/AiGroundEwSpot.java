package com.yourname.radaraddon.ew;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * 一座 AI 地面干扰站。必须独立顶层类，禁止塞进 Index/BE 内部 record。
 */
public final class AiGroundEwSpot {
    public final BlockPos pos;
    public final Vec3 world;
    public final long shipId;
    public final boolean noiseActive;
    public final long updatedTick;

    public AiGroundEwSpot(BlockPos pos, Vec3 world, long shipId) {
        this(pos, world, shipId, false, Long.MIN_VALUE);
    }

    public AiGroundEwSpot(BlockPos pos, Vec3 world, long shipId, boolean noiseActive, long updatedTick) {
        this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
        this.world = world == null ? Vec3.ZERO : world;
        this.shipId = shipId;
        this.noiseActive = noiseActive;
        this.updatedTick = updatedTick;
    }
}
