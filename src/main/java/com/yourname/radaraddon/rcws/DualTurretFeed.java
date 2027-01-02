package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.AircraftCannonRules;
import com.yourname.radaraddon.cannon.CannonAmmo;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import java.util.function.IntConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/** One supply case per slot. Old saves can still drain their original ammunition. */
public final class DualTurretFeed extends ItemStackHandler {
    public static final int MG = 0, GL = 1;
    private final Item loose, box, grenade;
    private final IntConsumer changed;
    private int belt;
    private final boolean grenadesOnly;

    public DualTurretFeed(Item loose, Item box, Item grenade, IntConsumer changed) {
        this(loose, box, grenade, changed, false);
    }

    DualTurretFeed(Item loose, Item box, Item grenade, IntConsumer changed, boolean grenadesOnly) {
        super(grenadesOnly ? 1 : 2);
        this.grenadesOnly = grenadesOnly;
        this.loose = loose;
        this.box = box;
        this.grenade = grenade;
        this.changed = changed;
    }

    static boolean accepts(int index, CannonAmmo type) {
        return index == GL ? type == CannonAmmo.HEI
                : index == MG && AircraftCannonProfile.HMG_127.accepts(type);
    }

    static int manualSlot(CannonAmmo type, boolean shift) {
        return type == CannonAmmo.HEI && !shift ? GL : MG;
    }

    private boolean permits(int index, CannonAmmo type) {
        return grenadesOnly ? index == 0 && accepts(GL, type) : accepts(index, type);
    }

    private int space(int index, ItemStack offer) {
        if (offer.isEmpty() || offer.getCount() != 1 || !(offer.getItem() instanceof CannonSupplyItem supply)
                || !permits(index, supply.type) || (index == MG && belt > 0)) return 0;
        ItemStack old = getStackInSlot(index);
        if (old.isEmpty()) return AircraftCannonRules.CAPACITY;
        return old.is(offer.getItem()) ? AircraftCannonRules.CAPACITY - CannonSupplyItem.rounds(old) : 0;
    }

    public int slot(ItemStack s) {
        if (!(s.getItem() instanceof CannonSupplyItem)) return -1;
        int n = CannonSupplyItem.rounds(s);
        if (n == 0) return -1;
        if (grenadesOnly) return space(0, s) >= n ? 0 : -1;
        if (space(GL, s) >= n) return GL;
        return space(MG, s) >= n ? MG : -1;
    }

    @Override public boolean isItemValid(int index, ItemStack s) {
        return (index == MG || index == GL) && index == slot(s);
    }

    @Override public ItemStack insertItem(int index, ItemStack s, boolean simulate) {
        if (!isItemValid(index, s)) return s;
        if (!simulate) refill(index, s);
        return ItemStack.EMPTY;
    }

    int refill(int index, ItemStack offer) {
        int free = space(index, offer);
        int taken = Math.min(free, CannonSupplyItem.rounds(offer));
        if (taken == 0) return 0;
        ItemStack stored = offer.copy();
        stored.getOrCreateTag().putInt("ammo", AircraftCannonRules.CAPACITY - free + taken);
        setStackInSlot(index, stored);
        changed.accept(index);
        return taken;
    }

    ItemStack unload(int index) {
        ItemStack old = extractItem(index, 64, false);
        return old.getItem() instanceof CannonSupplyItem supply
                ? CannonSupplyItem.partial(supply.type, CannonSupplyItem.rounds(old)) : old;
    }

    @Override protected void onContentsChanged(int slot) { changed.accept(-1); }

    public boolean ready(int index) {
        if (index == MG && belt > 0) return true;
        ItemStack stack = getStackInSlot(index);
        if (stack.getItem() instanceof CannonSupplyItem supply)
            return permits(index, supply.type) && CannonSupplyItem.rounds(stack) > 0;
        if (grenadesOnly) return false;
        return index == GL ? stack.is(grenade) : stack.is(loose) || (stack.is(box) && !stack.isDamaged());
    }

    void consume(int index) {
        if (index == MG && belt > 0) {
            belt--;
            changed.accept(-1);
        } else if (getStackInSlot(index).getItem() instanceof CannonSupplyItem) {
            ItemStack stack = getStackInSlot(index);
            int left = CannonSupplyItem.rounds(stack) - 1;
            if (left <= 0) setStackInSlot(index, ItemStack.EMPTY);
            else {
                stack.getOrCreateTag().putInt("ammo", left);
                changed.accept(-1);
            }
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
        safe.putInt("Size", grenadesOnly ? 1 : 2);
        super.deserializeNBT(safe);
        belt = grenadesOnly ? 0 : Math.max(0, Math.min(BreadHmgRules.BELT - 1, tag.getInt("ammo")));
    }
}
