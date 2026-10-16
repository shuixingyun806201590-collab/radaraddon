package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class DroneStationMenu extends AbstractContainerMenu {

	private final BlockPos blockPos;
	public WingmanMode mode = WingmanMode.HOLD;
	public boolean bound;
	public String status = "";
	public int selected;
	public int boundCount;
	public boolean fireAsk;
	public int behaviorOrd;
	public boolean hasGps;
	public double gpsX;
	public double gpsY;
	public double gpsZ;
	public int iffCode;
	public int profileOrd;
	public double cruiseAlt = Double.NaN;
	public int selectedMask = 1;
	public java.util.List<WingmanStripSnap> strips = java.util.List.of(
			WingmanStripSnap.EMPTY, WingmanStripSnap.EMPTY, WingmanStripSnap.EMPTY, WingmanStripSnap.EMPTY);

	public DroneStationMenu(int id, Inventory inv, BlockPos pos) {
		super(RadarAddonMod.DRONE_STATION_MENU.get(), id);
		this.blockPos = pos;
	}

	public BlockPos getBlockPos() {
		return blockPos;
	}

	@Override
	public ItemStack quickMoveStack(Player p, int i) {
		return ItemStack.EMPTY;
	}

	@Override
	public void removed(Player p) {
		super.removed(p);
		if (p instanceof ServerPlayer sp) {
			WingmanPilotIndex.closeStation(sp.getUUID(), blockPos);
		}
	}

	@Override
	public boolean stillValid(Player p) {
		return NetworkGuards.isPlayerNear(p, p.level(), blockPos, NetworkGuards.DEFAULT_BLOCK_RANGE);
	}
}
