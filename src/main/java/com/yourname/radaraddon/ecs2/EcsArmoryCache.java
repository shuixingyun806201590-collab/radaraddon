package com.yourname.radaraddon.ecs2;

import net.minecraft.core.BlockPos;

import java.util.List;

/** Cached block positions of fleet launchers and RCWS stations near one console. Top-level by rule. */
public record EcsArmoryCache(List<BlockPos> fleet, List<BlockPos> rcws, long atMs) {}
