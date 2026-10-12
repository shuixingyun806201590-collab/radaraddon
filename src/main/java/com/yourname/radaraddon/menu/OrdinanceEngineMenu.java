package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ordnance.OrdinanceEngineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/**
 * 发动机 GUI。走原版 clickMenuButton，不 bump 协议。
 */
public class OrdinanceEngineMenu extends AbstractContainerMenu {

	private final BlockPos pos;
	private final ContainerData data;

	public OrdinanceEngineMenu(int id, Inventory inv, BlockPos pos) {
		super(RadarAddonMod.ORDINANCE_ENGINE_MENU.get(), id);
		this.pos = pos;
		OrdinanceEngineBlockEntity eng = be(inv, pos);
		if (eng != null) {
			this.data = new OrdinanceEngineData(eng);
		} else {
			this.data = new SimpleContainerData(2);
		}
		addDataSlots(this.data);
	}

	public BlockPos pos() {
		return pos;
	}

	public float midAccel() {
		return data.get(0) / 100.0F;
	}

	public float termAccel() {
		return data.get(1) / 100.0F;
	}

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (!(player.level().getBlockEntity(pos) instanceof OrdinanceEngineBlockEntity eng)) {
			return false;
		}
		if (id >= 80 && id <= 95) {
			eng.apply(0.25F * (id - 79), eng.termAccel());
			return true;
		}
		if (id >= 96 && id <= 111) {
			eng.apply(eng.midAccel(), 0.25F * (id - 95));
			return true;
		}
		float mid = eng.midAccel();
		float term = eng.termAccel();
		float step = 0.25F;
		switch (id) {
			case 0 -> mid -= step;
			case 1 -> mid += step;
			case 2 -> term -= step;
			case 3 -> term += step;
			default -> {
				return false;
			}
		}
		eng.apply(mid, term);
		return true;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0;
	}

	private static OrdinanceEngineBlockEntity be(Inventory inv, BlockPos pos) {
		if (inv.player.level().getBlockEntity(pos) instanceof OrdinanceEngineBlockEntity eng) {
			return eng;
		}
		return null;
	}
}
