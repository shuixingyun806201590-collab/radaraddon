package com.yourname.radaraddon.guidance.aam;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 诱饵云采样。必须顶层 record：{@code CountermeasureCloud$Decoy} 会在制导 tick 下 CNF。
 */
public record CountermeasureDecoy(Vec3 pos, String type, UUID id) {}
