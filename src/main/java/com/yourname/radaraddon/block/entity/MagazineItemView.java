package com.yourname.radaraddon.block.entity;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.NotNull;

/**
 * 弹药库对外的物品能力。每次调用都转到 {@link MagazineBlockEntity#getItems()}，
 * 成区/换区后不用重建 LazyOptional，漏斗、机械臂放进去的就是界面和供弹读的那份库存。
 */
final class MagazineItemView implements IItemHandlerModifiable {

    private final MagazineBlockEntity owner;

    MagazineItemView(MagazineBlockEntity owner) {
        this.owner = owner;
    }

    @Override
    public int getSlots() {
        return owner.getItems().getSlots();
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return owner.getItems().getStackInSlot(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        return owner.getItems().insertItem(slot, stack, simulate);
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        return owner.getItems().extractItem(slot, amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return owner.getItems().getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return owner.getItems().isItemValid(slot, stack);
    }

    @Override
    public void setStackInSlot(int slot, @NotNull ItemStack stack) {
        owner.getItems().setStackInSlot(slot, stack);
    }
}
