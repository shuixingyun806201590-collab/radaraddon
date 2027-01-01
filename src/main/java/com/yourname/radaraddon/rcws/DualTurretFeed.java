package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.block.BreadHmgRules;
import java.util.function.IntConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/** Physical feed slots. A sealed box is opened only on the first accepted shot. */
public final class DualTurretFeed extends ItemStackHandler {
    public static final int MG = 0, GL = 1;
    private final Item loose, box, grenade;
    private final IntConsumer changed;
    private int belt;

    public DualTurretFeed(Item loose, Item box, Item grenade, IntConsumer changed) {
        super(2);
        this.loose = loose;
        this.box = box;
        this.grenade = grenade;
        this.changed = changed;
    }

    public int slot(ItemStack s) {
        if (s.isEmpty()) return -1;
        if (s.is(grenade)) return GL;
        if (s.is(loose) || (s.is(box) && s.getDamageValue() == 0)) return MG;
        return -1;
    }

    @Override public boolean isItemValid(int index, ItemStack s) {
        return (index == MG || index == GL) && index == slot(s);
    }

    @Override public ItemStack insertItem(int index, ItemStack s, boolean simulate) {
        ItemStack left = super.insertItem(index, s, simulate);
        if (!simulate && left.getCount() < s.getCount()) changed.accept(index);
        return left;
    }

    @Override protected void onContentsChanged(int slot) { changed.accept(-1); }

    public boolean ready(int index) {
        return (index == MG && belt > 0) || isItemValid(index, getStackInSlot(index));
    }

    void consume(int index) {
        if (index == MG && belt > 0) {
            belt--;
            changed.accept(-1);
        } else if (extractItem(index, 1, false).is(box)) {
            belt = BreadHmgRules.BELT - 1;
        }
    }

    ItemStack drainBelt() {
        int n = Math.min(belt, loose.getMaxStackSize());
        belt -= n;
        return n == 0 ? ItemStack.EMPTY : new ItemStack(loose, n);
    }

    @Override public CompoundTag serializeNBT() {
        CompoundTag tag = super.serializeNBT();
        tag.putInt("ammo", belt);
        return tag;
    }

    @Override public void deserializeNBT(CompoundTag tag) {
        CompoundTag safe = tag.copy();
        safe.putInt("Size", 2);
        super.deserializeNBT(safe);
        belt = Math.max(0, Math.min(BreadHmgRules.BELT - 1, tag.getInt("ammo")));
    }
}
