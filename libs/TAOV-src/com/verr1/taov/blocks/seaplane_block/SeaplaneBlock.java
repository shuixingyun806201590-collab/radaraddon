package com.verr1.taov.blocks.seaplane_block;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public class SeaplaneBlock extends HorizontalDirectionalBlock implements IBE<SeaplaneBlockEntity> {
   public static final String ID = "seaplane_block";

   public SeaplaneBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
      SeaplaneBlockEntity be = (SeaplaneBlockEntity)level.m_7702_(pos);
      if (be != null) {
         be.resetInducer();
      }

      super.m_6810_(state, level, pos, oldState, isMoving);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<SeaplaneBlockEntity> getBlockEntityClass() {
      return SeaplaneBlockEntity.class;
   }

   public BlockEntityType<? extends SeaplaneBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SeaplaneBlockEntity>)TaovMainBlockEntities.SEAPLANE_BLOCK.get();
   }
}
