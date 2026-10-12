package com.yourname.radaraddon.block.entity;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 加注机物品槽。必须独立顶层类，禁止 {@code MissileFuelerBlockEntity} 匿名 {@code ItemStackHandler}。
 */
public final class MissileFuelerItemHandler extends ItemStackHandler {
	private final MissileFuelerBlockEntity be;

	public MissileFuelerItemHandler(MissileFuelerBlockEntity be) {
		super(1);
		this.be = be;
	}

	@Override
	public boolean isItemValid(int slot, @NotNull ItemStack stack) {
		return be.fluidFromItem(stack);
	}

	@Override
	protected void onContentsChanged(int slot) {
		be.setChanged();
	}
}
