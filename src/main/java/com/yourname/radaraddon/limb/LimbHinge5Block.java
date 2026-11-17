package com.yourname.radaraddon.limb;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** LIMB-2 5x5 hinge: 5 x 5 x 5 cells ({@link LimbHingeBlock}); {@link #CELL} = which one. Top-level class. */
public class LimbHinge5Block extends LimbHingeBlock {
	public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, 124);

	public LimbHinge5Block() {
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CELL, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, CELL);
	}

	@Override
	public int size() {
		return 5;
	}

	@Override
	public int cell(BlockState state) {
		return state.getValue(CELL);
	}

	@Override
	public BlockState withCell(BlockState state, int cell) {
		return state.setValue(CELL, cell);
	}
}
