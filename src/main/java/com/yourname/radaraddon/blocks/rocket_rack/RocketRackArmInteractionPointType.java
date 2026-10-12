package com.yourname.radaraddon.blocks.rocket_rack;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class RocketRackArmInteractionPointType extends ArmInteractionPointType {
    public RocketRackArmInteractionPointType(ResourceLocation id) {
        super(id);
    }

    @Override
    public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof RocketRackBlock) {
            return true;
        }
        return state.isAir() && ContraptionRackAccess.blockEntityAt(level, pos) instanceof RocketRackBlockEntity;
    }

    @Override
    public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
        return new RocketRackArmInteractionPoint(this, level, pos, state);
    }
}
