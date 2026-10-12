package com.yourname.radaraddon.menu;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

import java.util.function.Predicate;

/**
 * 机器槽过滤。必须独立顶层类：挂在 Menu 上的匿名 {@code SlotItemHandler}
 * 会变成 {@code Menu$1}，Forge 开 GUI 直接 CNF 崩服。
 */
public final class FilterItemSlot extends SlotItemHandler {

	private final Predicate<ItemStack> allow;

	public FilterItemSlot(IItemHandler handler, int index, int x, int y, Predicate<ItemStack> allow) {
		super(handler, index, x, y);
		this.allow = allow;
	}

	@Override
	public boolean mayPlace(@NotNull ItemStack stack) {
		return allow != null && allow.test(stack);
	}
}
