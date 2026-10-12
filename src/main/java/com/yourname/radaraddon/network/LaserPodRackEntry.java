package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;

/**
 * 光电吊舱挂架一行。必须顶层类：tick 同步时 Forge 加载器找不到内部 record。
 */
public record LaserPodRackEntry(BlockPos rackPos, boolean loaded, int count, byte kind) {}
