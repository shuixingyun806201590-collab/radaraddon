package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;

/**
 * 注油机 GUI 一行。必须顶层类：tick 同步时 Forge 加载器找不到内部 record。
 */
public record MissileFuelerCell(BlockPos pos, byte kind, byte fuelPct, byte targetPct, boolean filling) {}
