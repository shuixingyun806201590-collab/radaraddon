package com.yourname.radaraddon.ew;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * 一座开机地面干扰站。必须独立顶层类，禁止塞进 Index/BE 内部 record（tick 会 CNF）。
 */
public final class GroundEwSpot {
    public final BlockPos pos;
    public final Vec3 world;
    public final int iffCode;
    public final long shipId;

    public GroundEwSpot(BlockPos pos, Vec3 world, int iffCode, long shipId) {
        this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
        this.world = world == null ? Vec3.ZERO : world;
        this.iffCode = iffCode;
        this.shipId = shipId;
    }
}
