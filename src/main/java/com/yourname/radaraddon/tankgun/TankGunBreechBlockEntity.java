package com.yourname.radaraddon.tankgun;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

/** TKG-1 tank gun breech block entity: CBC's quick-firing breech under the tank gun's own type. Top-level class. */
public class TankGunBreechBlockEntity extends QuickfiringBreechBlockEntity {
	public TankGunBreechBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}
}
