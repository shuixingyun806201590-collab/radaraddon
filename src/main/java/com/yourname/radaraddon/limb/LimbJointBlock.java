package com.yourname.radaraddon.limb;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * LIMB-1 / LIMB-2 1x1 hinge (knuckle): put between two segments of a limb, {@link #FACING} along it toward its tip. On
 * assembly it starts a new moving segment and is that segment's pivot (its centre); it turns with that segment. A plain
 * block (no block entity): the limb base reads it. Shape: {@link LimbHingeShape}, n = 1. Top-level class.
 */
public class LimbJointBlock extends LimbHingeBlock {

	public LimbJointBlock() {
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	public int size() {
		return 1;
	}

	/** This state is a hinge (any size) of a limb running toward {@code facing}. */
	public static boolean along(BlockState state, Direction facing) {
		return state.getBlock() instanceof LimbHingeBlock && LimbHingeBlock.facing(state) == facing;
	}
}
