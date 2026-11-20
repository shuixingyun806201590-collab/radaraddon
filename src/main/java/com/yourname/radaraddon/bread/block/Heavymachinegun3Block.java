package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.block.entity.Heavymachinegun3BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class Heavymachinegun3Block extends BreadHmgBlock {
	private static final VoxelShape NORTH = Block.box(4, 3, -16, 12, 12, 29);
	private static final VoxelShape EAST = Block.box(-13, 3, 4, 32, 12, 12);
	private static final VoxelShape WEST = Block.box(-16, 3, 4, 29, 12, 12);
	private static final VoxelShape SOUTH = Block.box(4, 3, -13, 12, 12, 32);

	@Override public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Heavymachinegun3BlockEntity(pos, state); }

	@Override protected VoxelShape outline(BlockState state) {
		return switch (state.getValue(FACING)) {
			case EAST -> EAST;
			case WEST -> WEST;
			case SOUTH -> SOUTH;
			default -> NORTH;
		};
	}
}
