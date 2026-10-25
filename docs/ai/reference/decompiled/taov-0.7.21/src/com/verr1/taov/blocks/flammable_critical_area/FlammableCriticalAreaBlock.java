package com.verr1.taov.blocks.flammable_critical_area;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import org.jetbrains.annotations.Nullable;

public class FlammableCriticalAreaBlock extends Block {
   public FlammableCriticalAreaBlock(Properties props) {
      super(props);
   }

   public boolean isFlammable(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
      return true;
   }

   public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
      return 30;
   }

   public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
      return 4;
   }

   public void onCaughtFire(BlockState state, Level level, BlockPos pos, Direction face, @Nullable LivingEntity igniter) {
      super.onCaughtFire(state, level, pos, face, igniter);
      if (!level.f_46443_ && level.f_46441_.m_188501_() < 0.7F) {
         level.m_46961_(pos, false);
      }
   }
}
