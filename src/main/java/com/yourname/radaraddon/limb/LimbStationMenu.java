package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** LIMB-11: the station's screen's menu - no slots; open while the player stays near the station. Top-level class. */
public final class LimbStationMenu extends AbstractContainerMenu {
	private final BlockPos pos;

	public LimbStationMenu(int id, Inventory inv, BlockPos pos) {
		super(LimbRegistry.STATION_MENU.get(), id);
		this.pos = pos;
	}

	public BlockPos pos() {
		return pos;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return player.isAlive() && player.level().getBlockEntity(pos) instanceof LimbStationBlockEntity
				&& ShipBlockAccess.isPlayerNear(player, player.level(), pos, LimbStationRules.ISSUE_RANGE);
	}
}
