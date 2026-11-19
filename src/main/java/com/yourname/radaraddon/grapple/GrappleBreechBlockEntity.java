package com.yourname.radaraddon.grapple;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

/** GRP-1 winch breech block entity: CBC's quick-firing breech under the grapple block's own type. Top-level class. */
public class GrappleBreechBlockEntity extends QuickfiringBreechBlockEntity {
	public GrappleBreechBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}
}
