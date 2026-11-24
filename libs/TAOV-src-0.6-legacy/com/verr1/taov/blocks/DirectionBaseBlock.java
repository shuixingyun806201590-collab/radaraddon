package com.verr1.taov.blocks;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.NotNull;

public class DirectionBaseBlock extends DirectionalBlock {
   protected DirectionBaseBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public BlockState m_5573_(@NotNull BlockPlaceContext context) {
      Direction facing = this.getFacingForPlacement(context);
      return (BlockState)this.m_49966_().m_61124_(f_52588_, facing);
   }

   protected Direction getFacingForPlacement(BlockPlaceContext context) {
      Direction facing = context.m_7820_().m_122424_();
      if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
         facing = facing.m_122424_();
      }

      return facing;
   }

   protected void m_7926_(@NotNull Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{f_52588_});
   }
}
