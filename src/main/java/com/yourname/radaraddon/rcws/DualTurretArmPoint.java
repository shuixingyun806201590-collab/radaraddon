package com.yourname.radaraddon.rcws;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

final class DualTurretArmPoint extends ArmInteractionPoint {
    DualTurretArmPoint(DualTurretArmType type, Level level, BlockPos pos, BlockState state) {
        super(type, level, pos, state);
    }

    @Override public ItemStack insert(ItemStack stack, boolean simulate) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof DualTurretEntity be
                ? be.insert(stack, simulate) : stack;
    }
    @Override public ItemStack extract(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
}
