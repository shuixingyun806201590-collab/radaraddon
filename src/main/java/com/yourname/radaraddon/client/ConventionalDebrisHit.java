package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Loaded collision voxel, with a world-space contact normal (including rotated ships). */
public record ConventionalDebrisHit(Vec3 point, Vec3 normal, BlockState state,
        BlockPos block, long shipId) {}
