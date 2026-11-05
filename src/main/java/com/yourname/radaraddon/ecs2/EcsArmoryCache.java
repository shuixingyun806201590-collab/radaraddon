package com.yourname.radaraddon.ecs2;

import net.minecraft.core.BlockPos;

import java.util.List;

/** Cached block positions of fleet launchers and RCWS stations near one console. Top-level by rule. */
/** {@code ram}: ART-INT-1 SeaRAM turrets; {@code beam}: LZ-1 small beam point-defence turrets. */
public record EcsArmoryCache(List<BlockPos> fleet, List<BlockPos> rcws, List<BlockPos> ram, List<BlockPos> beam, long atMs) {}
