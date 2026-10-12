package com.yourname.radaraddon.guidance;

import net.minecraft.world.phys.Vec3;

/**
 * 比例导引导航指令。必须顶层 record：{@code ProportionalNav$Cmd} 会在制导 tick 下 CNF。
 */
public record ProportionalNavCmd(
        Vec3 desiredDir, Vec3 accelMps2, double closingMps, double omegaRadPerSec, double leadAhead
) {}
