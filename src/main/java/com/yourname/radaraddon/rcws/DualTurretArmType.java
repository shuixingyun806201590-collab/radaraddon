package com.yourname.radaraddon.rcws;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class DualTurretArmType extends ArmInteractionPointType {
    public DualTurretArmType() { super(new ResourceLocation("radaraddon", "amphibious_dual_turret")); }

    @Override public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
        return state != null && state.getBlock() instanceof DualTurretBlock;
    }
    @Override public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
        return new DualTurretArmPoint(this, level, pos, state);
    }
}
