package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b magazine block entity: {@link #CAPACITY} slots of one CBCMS standard shell each (the fuze stays in the item's
 * BlockEntityTag, as CBC keeps it). The gun takes from it through {@link #takeOne()}. Top-level class.
 */
public class GiantAmmoBoxBlockEntity extends BlockEntity {
    /** Standard shells per block (2x2, each 1 block long along the gun axis). */
    public static final int CAPACITY = 4;

    final GiantShellSlots items = new GiantShellSlots(CAPACITY, this::setChanged);
    private LazyOptional<ItemStackHandler> cap = LazyOptional.of(() -> items);

    public GiantAmmoBoxBlockEntity(BlockPos pos, BlockState state) {
        super(GiantRegistry.AMMO_BE.get(), pos, state);
    }

    public int count() {
        int n = 0;
        for (int i = 0; i < CAPACITY; i++) if (!items.getStackInSlot(i).isEmpty()) n++;
        return n;
    }

    /** Puts shells from held (one per slot); creative players keep theirs. Returns how many went in. */
    int insert(ItemStack held, boolean creative) {
        int put = 0;
        for (int i = 0; i < CAPACITY && !held.isEmpty(); i++) {
            if (!items.getStackInSlot(i).isEmpty()) continue;
            ItemStack one = held.copy();
            one.setCount(1);
            items.setStackInSlot(i, one);
            if (!creative) held.shrink(1);
            put++;
            if (creative && put >= CAPACITY) break;
        }
        return put;
    }

    public ItemStack takeOne() {
        for (int i = CAPACITY - 1; i >= 0; i--) {
            ItemStack s = items.extractItem(i, 1, false);
            if (!s.isEmpty()) return s;
        }
        return ItemStack.EMPTY;
    }

    void dropAll() {
        if (level == null || level.isClientSide) return;
        for (int i = 0; i < CAPACITY; i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5, s.copy());
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Shells", items.serializeNBT());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Shells")) items.deserializeNBT(tag.getCompound("Shells"));
    }

    @NotNull
    @Override
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> c, @Nullable Direction side) {
        return c == ForgeCapabilities.ITEM_HANDLER ? cap.cast() : super.getCapability(c, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        cap.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        cap = LazyOptional.of(() -> items);
    }
}
