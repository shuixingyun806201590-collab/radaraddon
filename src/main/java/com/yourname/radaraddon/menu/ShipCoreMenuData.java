package com.yourname.radaraddon.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.Consumer;

/** What NetworkHooks.openScreen writes for the ship AI core's screen (SH-3): the core's shipyard position. Top-level class. */
public final class ShipCoreMenuData implements Consumer<FriendlyByteBuf> {
	private final BlockPos pos;

	public ShipCoreMenuData(BlockPos pos) {
		this.pos = pos.immutable();
	}

	@Override
	public void accept(FriendlyByteBuf buf) {
		buf.writeBlockPos(pos);
	}
}
