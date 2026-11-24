package com.verr1.taov.misc.explosion;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public record ExplosionQueryResult(BlockState state, FluidState fluidState, BlockPos actualPosition, double nerf) {
}
