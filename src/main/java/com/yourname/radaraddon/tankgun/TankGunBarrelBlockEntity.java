package com.yourname.radaraddon.tankgun;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;

/** TKG-1 tank gun barrel block entity: CBC's big cannon block entity under the tank gun's own type, no extra rules. Top-level class. */
public class TankGunBarrelBlockEntity extends BigCannonBlockEntity {
	public TankGunBarrelBlockEntity(BlockEntityType<? extends BigCannonBlockEntity> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}
}
