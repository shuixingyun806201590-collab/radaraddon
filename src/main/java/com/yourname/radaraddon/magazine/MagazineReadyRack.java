package com.yourname.radaraddon.magazine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/** 十发待发架。物品在架上，循环只记种类，不另造一发。 */
public final class MagazineReadyRack {

    public static final int COUNT = 10;

    public boolean notify = true;
    public Runnable onChange = () -> {};
    public boolean locked;
    public int cycleLen;
    public int cursor;
    public final ItemStack[] pattern = new ItemStack[COUNT];

    public final ItemStackHandler shells = new ItemStackHandler(COUNT) {
        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected int getStackLimit(int slot, @NotNull ItemStack stack) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return !locked && isShell(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            if (notify && onChange != null) onChange.run();
        }
    };

    public MagazineReadyRack() {
        for (int i = 0; i < COUNT; i++) pattern[i] = ItemStack.EMPTY;
    }

    public static boolean isShell(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && MagazineAmmoFilter.isAllowed(stack)
                && !MagazineAmmoSize.isPowder(stack);
    }

    public ItemStack front() {
        ItemStack stack = shells.getStackInSlot(0);
        return stack.isEmpty() ? ItemStack.EMPTY : stack;
    }

    public ItemStack wanted(int index) {
        if (index < 0 || index >= COUNT) return ItemStack.EMPTY;
        ItemStack have = shells.getStackInSlot(index);
        if (!have.isEmpty()) return have;
        if (!locked) return ItemStack.EMPTY;
        return patternAt(index);
    }

    public boolean ghost(int index) {
        return locked && shells.getStackInSlot(index).isEmpty() && !patternAt(index).isEmpty();
    }

    /** Native guns select a pocket by item, without consuming a ghost or reordering the locked feed program. */
    public ItemStack takeMatching(net.minecraft.world.item.Item item, ItemStackHandler magazine) {
        return takeSelected(i -> {
            ItemStack stack = shells.getStackInSlot(i);
            return !stack.isEmpty() && stack.getItem() == item;
        }, () -> takeFront(magazine), i -> {
            ItemStack taken = shells.extractItem(i, 1, false);
            if (locked) replenish(magazine);
            return taken;
        }, ItemStack.EMPTY);
    }

    /** The first round advances the cyclic program. Picking a specific later round only opens that pocket. */
    public static <T> T takeSelected(java.util.function.IntPredicate matches, java.util.function.Supplier<T> advance,
                                    java.util.function.IntFunction<T> takePocket, T empty) {
        if (matches.test(0)) return advance.get();
        for (int i = 1; i < COUNT; i++) if (matches.test(i)) return takePocket.apply(i);
        return empty;
    }

    public ItemStack takeFront(ItemStackHandler magazine) {
        ItemStack front = shells.getStackInSlot(0);
        if (!isShell(front)) return ItemStack.EMPTY;
        ItemStack one = front.copy();
        one.setCount(1);
        ItemStack[] next = new ItemStack[COUNT];
        for (int i = 0; i < COUNT - 1; i++) {
            ItemStack stack = shells.getStackInSlot(i + 1);
            next[i] = stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
        }
        next[COUNT - 1] = ItemStack.EMPTY;
        if (locked && cycleLen > 0) cursor = Math.floorMod(cursor + 1, cycleLen);
        boolean prev = notify;
        notify = false;
        try {
            for (int i = 0; i < COUNT; i++) shells.setStackInSlot(i, next[i]);
        } finally {
            notify = prev;
        }
        replenish(magazine);
        if (onChange != null) onChange.run();
        return one;
    }

    public boolean tryLock(ItemStackHandler magazine) {
        int len = 0;
        while (len < COUNT && isShell(shells.getStackInSlot(len))) len++;
        if (len <= 0) return false;
        cycleLen = len;
        cursor = 0;
        for (int i = 0; i < COUNT; i++) {
            if (i < len) {
                pattern[i] = shells.getStackInSlot(i).copy();
                pattern[i].setCount(1);
            } else {
                pattern[i] = ItemStack.EMPTY;
            }
        }
        locked = true;
        replenish(magazine);
        if (onChange != null) onChange.run();
        return true;
    }

    public void unlock() {
        locked = false;
        cycleLen = 0;
        cursor = 0;
        for (int i = 0; i < COUNT; i++) pattern[i] = ItemStack.EMPTY;
        if (onChange != null) onChange.run();
    }

    public boolean replenish(ItemStackHandler magazine) {
        if (!locked || cycleLen <= 0 || magazine == null) return false;
        boolean moved = false;
        for (int i = 0; i < COUNT; i++) {
            if (!shells.getStackInSlot(i).isEmpty()) continue;
            ItemStack tmpl = patternAt(i);
            if (!isShell(tmpl)) continue;
            if (pull(magazine, tmpl, i)) moved = true;
        }
        return moved;
    }

    public void clear() {
        boolean prev = notify;
        notify = false;
        try {
            for (int i = 0; i < COUNT; i++) {
                shells.setStackInSlot(i, ItemStack.EMPTY);
                pattern[i] = ItemStack.EMPTY;
            }
        } finally {
            notify = prev;
        }
        locked = false;
        cycleLen = 0;
        cursor = 0;
    }

    public void write(CompoundTag tag) {
        tag.put("Rack", shells.serializeNBT());
        tag.putBoolean("RackLock", locked);
        tag.putInt("RackCycle", cycleLen);
        tag.putInt("RackCursor", cursor);
        ListTag list = new ListTag();
        int n = Math.max(0, Math.min(COUNT, cycleLen));
        for (int i = 0; i < n; i++) {
            CompoundTag one = new CompoundTag();
            ItemStack stack = pattern[i] == null ? ItemStack.EMPTY : pattern[i];
            if (!stack.isEmpty()) stack.save(one);
            list.add(one);
        }
        tag.put("RackPattern", list);
    }

    public void read(CompoundTag tag) {
        boolean prev = notify;
        notify = false;
        try {
            if (tag.contains("Rack")) shells.deserializeNBT(tag.getCompound("Rack"));
            locked = tag.getBoolean("RackLock");
            cycleLen = Math.max(0, Math.min(COUNT, tag.getInt("RackCycle")));
            cursor = cycleLen <= 0 ? 0 : Math.floorMod(tag.getInt("RackCursor"), cycleLen);
            for (int i = 0; i < COUNT; i++) pattern[i] = ItemStack.EMPTY;
            if (tag.contains("RackPattern", Tag.TAG_LIST)) {
                ListTag list = tag.getList("RackPattern", Tag.TAG_COMPOUND);
                int n = Math.min(cycleLen, list.size());
                for (int i = 0; i < n; i++) pattern[i] = ItemStack.of(list.getCompound(i));
            }
        } finally {
            notify = prev;
        }
    }

    private ItemStack patternAt(int index) {
        if (!locked || cycleLen <= 0) return ItemStack.EMPTY;
        ItemStack stack = pattern[Math.floorMod(cursor + index, cycleLen)];
        return stack == null ? ItemStack.EMPTY : stack;
    }

    private boolean pull(ItemStackHandler magazine, ItemStack tmpl, int rackIndex) {
        for (int i = 0; i < magazine.getSlots(); i++) {
            ItemStack stack = magazine.getStackInSlot(i);
            if (!MagazineAmmoFilter.sameAmmo(stack, tmpl)) continue;
            ItemStack one = stack.copy();
            one.setCount(1);
            if (stack.getCount() <= 1) {
                magazine.setStackInSlot(i, ItemStack.EMPTY);
            } else {
                ItemStack left = stack.copy();
                left.shrink(1);
                magazine.setStackInSlot(i, left);
            }
            shells.setStackInSlot(rackIndex, one);
            return true;
        }
        return false;
    }
}
