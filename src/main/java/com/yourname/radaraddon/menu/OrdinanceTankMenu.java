package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/**
 * 油箱当量罐 GUI。走原版 clickMenuButton，不 bump 协议。
 */
public class OrdinanceTankMenu extends AbstractContainerMenu {

	private final BlockPos pos;
	private final ContainerData data;

	public OrdinanceTankMenu(int id, Inventory inv, BlockPos pos) {
		super(RadarAddonMod.ORDINANCE_TANK_MENU.get(), id);
		this.pos = pos;
		OrdinanceTankBlockEntity tank = be(inv, pos);
		if (tank != null) {
			this.data = new OrdinanceTankData(tank);
		} else {
			this.data = new SimpleContainerData(4);
		}
		addDataSlots(this.data);
	}

	public BlockPos pos() {
		return pos;
	}

	public int dieselQuota() {
		return data.get(0);
	}

	public int heQuota() {
		return data.get(1);
	}

	public int dieselFilled() {
		return data.get(2);
	}

	public boolean configured() {
		return data.get(3) != 0;
	}

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (!(player.level().getBlockEntity(pos) instanceof OrdinanceTankBlockEntity tank)) {
			return false;
		}
		if (id >= 0 && id <= 20) {
			int d = id * 500;
			int h = tank.configured() ? tank.heQuota() : 5000;
			tank.applySplit(d, h);
			return true;
		}
		if (id >= 40 && id <= 60) {
			int h = (id - 40) * 500;
			int d = tank.configured() ? tank.dieselQuota() : 5000;
			tank.applySplit(d, h);
			return true;
		}
		return false;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0;
	}

	private static OrdinanceTankBlockEntity be(Inventory inv, BlockPos pos) {
		if (inv.player.level().getBlockEntity(pos) instanceof OrdinanceTankBlockEntity tank) {
			return tank;
		}
		return null;
	}
}
