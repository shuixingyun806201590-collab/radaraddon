package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ship.core.ShipCoreBlockEntity;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The ship AI core's screen state (SH-3): status and settings as container data (ShipCoreData, vanilla sync, no packet of our own);
 * changes go up as ShipCoreCommandPacket on the ext channel. Top-level class.
 */
public class ShipCoreMenu extends AbstractContainerMenu {
	private final BlockPos pos;
	private final ContainerData data;

	public ShipCoreMenu(int id, Inventory inv, BlockPos pos) {
		super(RadarAddonMod.SHIP_AI_CORE_MENU.get(), id);
		this.pos = pos.immutable();
		ContainerData d = null;
		if (inv.player instanceof ServerPlayer sp && sp.level() instanceof ServerLevel sl) {
			BlockEntity be = ExistingBlockEntities.get(sl, pos);
			if (be instanceof ShipCoreBlockEntity core) d = new ShipCoreData(sl, core, sp);
		}
		this.data = d != null ? d : new SimpleContainerData(ShipCoreData.COUNT);
		addDataSlots(this.data);
	}

	public BlockPos getBlockPos() {
		return pos;
	}

	public int get(int slot) {
		return data.get(slot);
	}

	/** Two short slots back into one int (ShipCoreData.hi / lo). */
	public int getInt(int hiSlot, int loSlot) {
		return (data.get(hiSlot) << 16) | (data.get(loSlot) & 0xFFFF);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		if (player == null || player.level() == null) return false;
		return ShipBlockAccess.isPlayerNear(player, player.level(), pos, 12.0);
	}
}
