package com.yourname.radaraddon.bread.block.entity;

import com.yourname.radaraddon.aps.ApsFireControl;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.SidedInvWrapper;

import javax.annotation.Nullable;
import java.util.stream.IntStream;

/** 垂直发射单元头：装载反导导弹，需下方两节尾管。 */
public class GroundmissilelauncherheadBlockEntity extends RandomizableContainerBlockEntity implements WorldlyContainer {
    private NonNullList<ItemStack> stacks = NonNullList.withSize(27, ItemStack.EMPTY);
    private final LazyOptional<? extends IItemHandler>[] handlers = SidedInvWrapper.create(this, Direction.values());
    private int cooldown;

    public GroundmissilelauncherheadBlockEntity(BlockPos pos, BlockState state) {
        super(MianbaosModernwarfareModBlockEntities.GROUNDMISSILELAUNCHERHEAD.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GroundmissilelauncherheadBlockEntity be) {
        if (be.cooldown > 0) {
            be.cooldown--;
            be.setChanged();
        }
    }

    public int getCooldown() { return cooldown; }
    public void setCooldown(int c) { this.cooldown = Math.max(0, c); setChanged(); }

    public boolean isStructurallyReady(Level level) {
        if (level == null) return false;
        BlockPos p = getBlockPos();
        return level.getBlockState(p.below()).is(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERTAIL.get())
                && level.getBlockState(p.below(2)).is(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERTAIL.get());
    }

    public int countAntimissile() {
        int n = 0;
        for (ItemStack s : stacks) {
            if (ApsFireControl.isAntimissileStack(s)) n += s.getCount();
        }
        return n;
    }

    public boolean consumeOneAntimissile() {
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack s = stacks.get(i);
            if (!ApsFireControl.isAntimissileStack(s)) continue;
            s.shrink(1);
            if (s.isEmpty()) stacks.set(i, ItemStack.EMPTY);
            setChanged();
            return true;
        }
        return false;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        stacks = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        if (!tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, stacks);
        cooldown = tag.getInt("aps_cd");
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, stacks);
        tag.putInt("aps_cd", cooldown);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithFullMetadata();
    }

    @Override
    public int getContainerSize() { return stacks.size(); }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : stacks) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    protected Component getDefaultName() {
        return Component.literal("VLS / 反导发射单元");
    }

    @Override
    protected NonNullList<ItemStack> getItems() { return stacks; }

    @Override
    protected void setItems(NonNullList<ItemStack> items) { this.stacks = items; }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return ChestMenu.threeRows(id, inv, this);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return IntStream.range(0, getContainerSize()).toArray();
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction dir) {
        return ApsFireControl.isAntimissileStack(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction dir) {
        return true;
    }

    @Override
    public boolean canPlaceItem(int index, ItemStack stack) {
        return ApsFireControl.isAntimissileStack(stack);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (!remove && cap == ForgeCapabilities.ITEM_HANDLER && side != null) {
            return handlers[side.ordinal()].cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        for (LazyOptional<? extends IItemHandler> h : handlers) h.invalidate();
    }
}
