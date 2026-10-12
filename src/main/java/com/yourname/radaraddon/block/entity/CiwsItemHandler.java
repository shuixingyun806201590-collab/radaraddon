package com.yourname.radaraddon.block.entity;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 近防炮弹药槽。必须独立顶层类，禁止 {@code CiwsBlockEntity} 匿名 {@code ItemStackHandler}。
 */
public final class CiwsItemHandler extends ItemStackHandler {
	private final Runnable onChange;

	public CiwsItemHandler(Runnable onChange) {
		super(2);
		this.onChange = onChange;
	}

	@Override
	public boolean isItemValid(int slot, @NotNull ItemStack stack) {
		if (slot == CiwsBlockEntity.SLOT_IRON) return CiwsBlockEntity.isIronLoad(stack);
		if (slot == CiwsBlockEntity.SLOT_POWDER) return CiwsBlockEntity.isPowderLoad(stack);
		return false;
	}

	@Override
	protected void onContentsChanged(int slot) {
		if (onChange != null) onChange.run();
	}
}
