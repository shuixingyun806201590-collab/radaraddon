package com.yourname.radaraddon.menu;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * 无 BE 时的占位槽。必须独立顶层类，禁止 Menu 匿名 {@code Slot}。
 */
public final class DeniedMenuSlot extends Slot {

	public DeniedMenuSlot(Container container, int index, int x, int y) {
		super(container, index, x, y);
	}

	@Override
	public boolean mayPlace(@NotNull ItemStack stack) {
		return false;
	}
}
