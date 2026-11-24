package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class ForbesAAGunArmInteractionType extends ArmInteractionPointType {
   public ForbesAAGunArmInteractionType(ResourceLocation id) {
      super(id);
   }

   public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
      return state.m_60713_((Block)TaovMainBlocks.FORBES_AA_GUN.get()) && level.m_7702_(pos) instanceof ForbesAAGunBlockEntity;
   }

   @Nullable
   public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
      return new ForbesAAGunArmInteractionPoint(this, level, pos, state);
   }
}
