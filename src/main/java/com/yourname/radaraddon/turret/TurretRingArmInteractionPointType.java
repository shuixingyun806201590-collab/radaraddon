package com.yourname.radaraddon.turret;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class TurretRingArmInteractionPointType extends ArmInteractionPointType {
    public TurretRingArmInteractionPointType(){super(new ResourceLocation("radaraddon","turret_ring"));}
    @Override public boolean canCreatePoint(Level level, BlockPos pos, BlockState state){
        return state!=null && (state.getBlock() instanceof TurretRingBlock || state.getBlock() instanceof TurretRingPartBlock);
    }
    @Override public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state){
        return new TurretRingArmPoint(this,level,pos,state);
    }
}
