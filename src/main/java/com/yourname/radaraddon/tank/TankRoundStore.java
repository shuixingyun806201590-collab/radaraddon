package com.yourname.radaraddon.tank;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/** Slot zero is the transfer tray / chamber. The remaining cells are the 22 carousel pockets
 * or a single manual handling tray. The cook-off path sees both, automation cannot steal a locked round. */
final class TankRoundStore extends ItemStackHandler {
    private final TankCannonBlockEntity gun;
    private int cursor;

    TankRoundStore(TankCannonBlockEntity gun) {
        super(gun.caliber() == 125 ? 23 : 2);
        this.gun = gun;
    }

    @Override public int getSlotLimit(int slot) { return 1; }
    @Override public boolean isItemValid(int slot, ItemStack stack) {
        TankAmmoKind kind = TankAmmoKind.of(stack);
        return slot > 0 && kind != null && kind.allowed(gun.caliber());
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return slot == 0 ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
    }

    @Override protected void onContentsChanged(int slot) {
        gun.setChanged();
    }

    int spares() {
        int count = 0;
        for (int i = 1; i < getSlots(); ++i) if (!getStackInSlot(i).isEmpty()) count++;
        return count;
    }

    int find(TankAmmoKind kind) {
        int n = getSlots() - 1;
        for (int i = 0; i < n; ++i) {
            int j = 1 + (cursor + i) % n;
            if (kind == TankAmmoKind.of(getStackInSlot(j))) return j;
        }
        return -1;
    }

    void swap(int slot) {
        ItemStack old = getStackInSlot(0);
        setStackInSlot(0, getStackInSlot(slot));
        setStackInSlot(slot, old);
        cursor = slot % (getSlots() - 1);
    }

    void consumeAll() {
        for (int i = 0; i < getSlots(); ++i) setStackInSlot(i, ItemStack.EMPTY);
    }

    CompoundTag save() {
        CompoundTag tag = serializeNBT();
        tag.putInt("Index", cursor);
        return tag;
    }

    void restore(CompoundTag tag) {
        int n = getSlots();
        tag.putInt("Size", n);
        deserializeNBT(tag);
        cursor = Math.floorMod(tag.getInt("Index"), n - 1);
        for (int i = 0; i < n; ++i) {
            ItemStack stack = getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (!isItemValid(1, stack)) stacks.set(i, ItemStack.EMPTY);
            else stack.setCount(1);
        }
    }
}
