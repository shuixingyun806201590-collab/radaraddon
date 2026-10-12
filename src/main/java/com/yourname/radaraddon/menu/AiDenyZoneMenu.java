package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AiDenyZoneBlockEntity;
import com.yourname.radaraddon.harbor.AiDenyZoneStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Button 0 = toggle. Button 1..4096 = set radius. No custom network packet.
 */
public class AiDenyZoneMenu extends AbstractContainerMenu {

	public static final int BTN_TOGGLE = 0;

	private final BlockPos pos;
	private final ContainerData data;

	public AiDenyZoneMenu(int id, BlockPos pos, int radius, boolean enabled) {
		super(RadarAddonMod.AI_DENY_ZONE_MENU.get(), id);
		this.pos = pos;
		this.data = new SimpleContainerData(2);
		this.data.set(0, Mth.clamp(radius, AiDenyZoneStorage.RADIUS_MIN, AiDenyZoneStorage.RADIUS_MAX));
		this.data.set(1, enabled ? 1 : 0);
		addDataSlots(this.data);
	}

	public BlockPos getBlockPos() {
		return pos;
	}

	public int getRadius() {
		return data.get(0);
	}

	public boolean isEnabled() {
		return data.get(1) != 0;
	}

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (player == null || player.level().isClientSide()) return false;
		BlockEntity be = player.level().getBlockEntity(pos);
		if (!(be instanceof AiDenyZoneBlockEntity zone)) return false;
		if (id == BTN_TOGGLE) {
			zone.toggleEnabled();
			data.set(1, zone.isEnabled() ? 1 : 0);
			data.set(0, zone.getRadius());
			return true;
		}
		if (id >= AiDenyZoneStorage.RADIUS_MIN && id <= AiDenyZoneStorage.RADIUS_MAX) {
			zone.setRadius(id);
			data.set(0, zone.getRadius());
			data.set(1, zone.isEnabled() ? 1 : 0);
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
}
