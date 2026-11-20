package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.block.entity.Heavymachinegun2BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class Heavymachinegun2Block extends BreadHmgBlock {
	private static final VoxelShape NORTH_SOUTH = Block.box(4, 3, -16, 12, 12, 32);
	private static final VoxelShape EAST_WEST = Block.box(-16, 3, 4, 32, 12, 12);

	@Override public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Heavymachinegun2BlockEntity(pos, state); }

	@Override protected VoxelShape outline(BlockState state) {
		Direction d = state.getValue(FACING);
		return d == Direction.EAST || d == Direction.WEST ? EAST_WEST : NORTH_SOUTH;
	}
}
