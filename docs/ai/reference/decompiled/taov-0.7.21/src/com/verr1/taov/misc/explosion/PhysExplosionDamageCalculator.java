package com.verr1.taov.misc.explosion;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public class PhysExplosionDamageCalculator {
   public Optional<Float> getBlockExplosionResistance(
      PhysicalExplosion exp, BlockGetter blockGetter, BlockPos blockPos, BlockState blockState, FluidState fluidState
   ) {
      return blockState.m_60795_() && fluidState.m_76178_()
         ? Optional.empty()
         : Optional.of(
            Math.max(
               blockState.getExplosionResistance(blockGetter, blockPos, exp.original), fluidState.getExplosionResistance(blockGetter, blockPos, exp.original)
            )
         );
   }

   public boolean shouldBlockExplode(PhysicalExplosion p_46094_, BlockGetter p_46095_, BlockPos p_46096_, BlockState p_46097_, float p_46098_) {
      return true;
   }
}
