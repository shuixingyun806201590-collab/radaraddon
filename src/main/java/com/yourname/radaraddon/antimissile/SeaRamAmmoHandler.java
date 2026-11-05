package com.yourname.radaraddon.antimissile;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * RAM-1 feed for hoppers, Create funnels / arms / belts (sides and bottom): one slot that takes only the bread portable
 * anti-missile round, up to eleven, straight into the AMMO block state. Nothing can be pulled out (rounds leave only by
 * firing or breaking the block). Top-level: capability object on the server tick path.
 */
public final class SeaRamAmmoHandler implements IItemHandler {
    private final SeaRamBlockEntity be;

    public SeaRamAmmoHandler(SeaRamBlockEntity be) {
        this.be = be;
    }

    @Override
    public int getSlots() {
        return 1;
    }

    /** What is loaded, shown as rounds (a copy; changing it changes nothing). */
    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        int n = be.ammo();
        return slot == 0 && n > 0 ? SeaRamBlockEntity.ammoStack(n) : ItemStack.EMPTY;
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (slot != 0 || stack.isEmpty() || !SeaRamBlockEntity.isAmmo(stack)) return stack;
        int take = SeaRamControl.accept(be.ammo(), stack.getCount());
        if (take <= 0) return stack;
        if (!simulate) be.addRounds(take);
        if (take >= stack.getCount()) return ItemStack.EMPTY;
        ItemStack rest = stack.copy();
        rest.shrink(take);
        return rest;
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        return ItemStack.EMPTY;
    }

    @Override
    public int getSlotLimit(int slot) {
        return SeaRamGeometry.CELLS;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return slot == 0 && SeaRamBlockEntity.isAmmo(stack);
    }
}
