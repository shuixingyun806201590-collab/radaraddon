package com.yourname.radaraddon.block;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandler;

/**
 * Create 机械臂：铁块进 0 槽、火药进 1 槽。
 */
public class CiwsArmInteractionPointType extends ArmInteractionPointType {

    public CiwsArmInteractionPointType(net.minecraft.resources.ResourceLocation id) {
        super(id);
    }

    @Override
    public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
        return state != null && state.getBlock() instanceof CiwsBlock;
    }

    @Override
    public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
        return new Point(this, level, pos, state);
    }

    private static final class Point extends ArmInteractionPoint {
        Point(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
            super(type, level, pos, state);
        }

        @Override
        public ItemStack insert(ItemStack stack, boolean simulate) {
            if (!(level.getBlockEntity(pos) instanceof CiwsBlockEntity be)) return stack;
            IItemHandler handler = be.getItems();
            if (CiwsBlockEntity.isIronLoad(stack)) {
                return handler.insertItem(CiwsBlockEntity.SLOT_IRON, stack, simulate);
            }
            if (CiwsBlockEntity.isPowderLoad(stack)) {
                return handler.insertItem(CiwsBlockEntity.SLOT_POWDER, stack, simulate);
            }
            return stack;
        }

        @Override
        public ItemStack extract(int slot, int amount, boolean simulate) {
            if (!(level.getBlockEntity(pos) instanceof CiwsBlockEntity be)) return ItemStack.EMPTY;
            IItemHandler handler = be.getItems();
            for (int i = 0; i < handler.getSlots(); i++) {
                if (!handler.getStackInSlot(i).isEmpty()) {
                    return handler.extractItem(i, amount, simulate);
                }
            }
            return ItemStack.EMPTY;
        }
    }
}
