package com.yourname.radaraddon.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** The ship AI core's menu provider (SH-3). Top-level class, as the project wants no anonymous MenuProvider. */
public final class ShipCoreMenuProvider implements MenuProvider {
	private final BlockPos pos;

	public ShipCoreMenuProvider(BlockPos pos) {
		this.pos = pos.immutable();
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.ship_ai_core");
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
		return new ShipCoreMenu(id, inv, pos);
	}
}
