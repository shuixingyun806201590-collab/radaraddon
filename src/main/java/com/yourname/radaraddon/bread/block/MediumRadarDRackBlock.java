package com.yourname.radaraddon.bread.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** The dedicated rail never switches between the legacy and alternate rounds. */
public final class MediumRadarDRackBlock extends Missile2rackBlock {
	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}
}
