package com.yourname.radaraddon.limb;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** LIMB-2 3x3 hinge: 3 x 3 x 3 cells ({@link LimbHingeBlock}); {@link #CELL} = which one. Top-level class. */
public class LimbHinge3Block extends LimbHingeBlock {
	public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, 26);

	public LimbHinge3Block() {
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CELL, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, CELL);
	}

	@Override
	public int size() {
		return 3;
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
