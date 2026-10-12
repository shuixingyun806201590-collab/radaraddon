package com.yourname.radaraddon.firecontrol;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** 火控锁。必须独立顶层类，禁止 {@code FireControlTarget$Track}。 */
public record FireControlTrack(
        long id,
        Vec3 pos,
        Vec3 vel,
        double dx, double dy, double dz,
        BlockPos radarPos
) {}
