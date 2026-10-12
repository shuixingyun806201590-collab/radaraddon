package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * CBC {@code GetItemStorage} wrapper so hoppers / default arm handlers can feed
 * assembled pylons the same way they feed big-cannon breeches.
 */
public final class ContraptionRackItemHandler implements IItemHandler {

	private final Contraption contraption;

	public ContraptionRackItemHandler(Contraption contraption) {
		this.contraption = contraption;
	}

	@Override
	public int getSlots() {
		return 1;
	}

	@Override
	@NotNull
	public ItemStack getStackInSlot(int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	@NotNull
	public ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
		if (contraption == null || stack == null || stack.isEmpty()) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		if (!(contraption.entity instanceof AbstractContraptionEntity)) {
			return stack;
		}
		ItemStack left = ContraptionRackAccess.tryInsert(
				(AbstractContraptionEntity) contraption.entity, stack, simulate);
		return left != null ? left : stack;
	}

	@Override
	@NotNull
	public ItemStack extractItem(int slot, int amount, boolean simulate) {
		return ItemStack.EMPTY;
	}

	@Override
	public int getSlotLimit(int slot) {
		return 1;
	}

	@Override
	public boolean isItemValid(int slot, @NotNull ItemStack stack) {
		return !stack.isEmpty();
	}
}
