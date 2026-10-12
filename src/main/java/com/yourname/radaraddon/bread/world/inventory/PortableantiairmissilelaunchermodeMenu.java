package com.yourname.radaraddon.bread.world.inventory;

import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * 肩射防空选弹。按钮走原版 clickMenuButton，不 bump 协议。禁止内部类。
 */
public class PortableantiairmissilelaunchermodeMenu extends AbstractContainerMenu {
	public static final int BTN_MISSILE_1 = 0;
	public static final int BTN_MISSILE_2 = 1;

	public final Player player;

	public PortableantiairmissilelaunchermodeMenu(int id, Inventory inv, FriendlyByteBuf data) {
		this(id, inv, data != null ? data.readBlockPos() : BlockPos.ZERO);
	}

	public PortableantiairmissilelaunchermodeMenu(int id, Inventory inv, BlockPos pos) {
		super(MianbaosModernwarfareModMenus.PORTABLEANTIAIRMISSILELAUNCHERMODE.get(), id);
		this.player = inv.player;
	}

	public String modeText() {
		return ManpadsLauncherOps.modeLabel(player.getMainHandItem());
	}

	@Override
	public boolean clickMenuButton(Player clicker, int id) {
		if (clicker == null || clicker.level().isClientSide) {
			return false;
		}
		return ManpadsLauncherOps.applyModeButton(clicker, id);
	}

	@Override
	public ItemStack quickMoveStack(Player playerIn, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player p) {
		return p != null && ManpadsLauncherOps.isLauncher(p.getMainHandItem());
	}
}
