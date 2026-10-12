package com.yourname.radaraddon.guidance;

import net.minecraft.world.phys.Vec3;

/**
 * 同 tick 目标预测快照。必须顶层 record：{@code SharedTargetPredict$Snapshot} 会在制导 tick 下 CNF。
 */
public record SharedTargetPredictSnap(
        Vec3 center, Vec3 velSmooth, double dx, double dy, double dz, long gameTime
) {}
