package com.yourname.radaraddon.ai.ship.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The ship AI core's block entity (SH-2): only tells {@link ShipCores} where the cores are (no data, no ticking). Top-level class. */
public class ShipCoreBlockEntity extends BlockEntity {
	public ShipCoreBlockEntity(BlockPos pos, BlockState state) {
		super(ShipCoreRegistry.CORE_BE.get(), pos, state);
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level != null && !level.isClientSide) ShipCores.loaded(level, worldPosition);
	}

	@Override
	public void setRemoved() {
		if (level != null && !level.isClientSide) ShipCores.removed(level, worldPosition);
		super.setRemoved();
	}

	@Override
	public void onChunkUnloaded() {
		if (level != null && !level.isClientSide) ShipCores.removed(level, worldPosition);
		super.onChunkUnloaded();
	}
}
