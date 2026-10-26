package com.yourname.radaraddon.munition;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.cannon.MountReload;
import com.yourname.radaraddon.bread.cannon.MountableAaLauncher;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class MunitionRackArmInteractionPointType extends ArmInteractionPointType {
    public MunitionRackArmInteractionPointType(net.minecraft.resources.ResourceLocation id) {
        super(id);
    }

    @Override
    public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
        if (state == null) return false;
        if (state.getBlock() instanceof MountableAaLauncher) return true;
        if (MountableWeaponRack.isFamily(state)) return true;
        LaserPodRackScan.Slot slot = LaserPodRackScan.classify(state, pos, ExistingBlockEntities.get(level, pos));
        if (isArmSlot(slot)) return true;
        // Assembled pylons are air in the world; keep the gumball point alive.
        return state.isAir() && isArmSlot(ContraptionRackAccess.classifyAt(level, pos));
    }

    @Override
    public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
        return new Point(this, level, pos, state);
    }

    private static boolean isArmSlot(LaserPodRackScan.Slot slot) {
        if (slot == null) return false;
        byte k = com.yourname.radaraddon.fleet.FleetRackKinds.base(slot.kind());
        return k != 10 && k != 11 && k != 12;
    }

    private static final class Point extends ArmInteractionPoint {
        Point(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
            super(type, level, pos, state);
        }

        @Override
        public ItemStack insert(ItemStack stack, boolean simulate) {
            ItemStack left = MountReload.insertWorldBlock(level, pos, stack, simulate);
            if (left.getCount() < stack.getCount()) {
                return left;
            }
            ItemStack assembled = ContraptionRackAccess.tryInsertAt(level, pos, stack, simulate);
            return assembled != null ? assembled : stack;
        }
    }
}
