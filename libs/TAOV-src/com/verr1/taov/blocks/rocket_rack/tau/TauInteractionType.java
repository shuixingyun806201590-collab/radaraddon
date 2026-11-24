package com.verr1.taov.blocks.rocket_rack.tau;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class TauInteractionType extends ArmInteractionPointType {
   public TauInteractionType(ResourceLocation id) {
      super(id);
   }

   public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
      return state.m_60713_((Block)TaovWeaponBlocks.TAU.get());
   }

   @Nullable
   public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
      return new ArmInteractionPoint(this, level, pos, state);
   }
}
