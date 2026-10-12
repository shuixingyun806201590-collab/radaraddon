package com.yourname.radaraddon.blocks.rocket_rack;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandler;

/**
 * Create 机械臂互动点 —— 让机械臂可以把火箭弹放入/取出挂架。
 */
public class RocketRackArmInteractionPoint extends ArmInteractionPoint {
    protected RocketRackArmInteractionPoint(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
        super(type, level, pos, state);
    }

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        BlockEntity raw = level.getBlockEntity(pos);
        if (!(raw instanceof RocketRackBlockEntity)) {
            raw = ContraptionRackAccess.blockEntityAt(level, pos);
        }
        if (raw instanceof RocketRackBlockEntity be) {
            IItemHandler handler = be.getInventory();
            for (int i = 0; i < handler.getSlots(); i++) {
                if (handler.isItemValid(i, stack)) {
                    ItemStack result = handler.insertItem(i, stack, simulate);
                    if (result.getCount() != stack.getCount()) {
                        if (!simulate && level instanceof ServerLevel sl && level.getBlockEntity(pos) == null) {
                            ContraptionRackAccess.flushBe(sl, pos);
                        }
                        return result;
                    }
                }
            }
        }
        ItemStack assembled = ContraptionRackAccess.tryInsertAt(level, pos, stack, simulate);
        return assembled != null ? assembled : stack;
    }

    @Override
    public ItemStack extract(int slot, int amount, boolean simulate) {
        BlockEntity raw = level.getBlockEntity(pos);
        if (!(raw instanceof RocketRackBlockEntity)) {
            raw = ContraptionRackAccess.blockEntityAt(level, pos);
        }
        if (raw instanceof RocketRackBlockEntity be) {
            IItemHandler handler = be.getInventory();
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack inSlot = handler.getStackInSlot(i);
                if (!inSlot.isEmpty()) {
                    ItemStack taken = handler.extractItem(i, Math.min(amount, inSlot.getCount()), simulate);
                    if (!simulate && !taken.isEmpty() && level instanceof ServerLevel sl
                            && level.getBlockEntity(pos) == null) {
                        ContraptionRackAccess.flushBe(sl, pos);
                    }
                    return taken;
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
