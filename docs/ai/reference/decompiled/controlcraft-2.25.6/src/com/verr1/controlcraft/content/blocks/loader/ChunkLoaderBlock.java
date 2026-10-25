package com.verr1.controlcraft.content.blocks.loader;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;

public class ChunkLoaderBlock extends Block implements IBE<ChunkLoaderBlockEntity> {
   public static final String ID = "chunk_loader";
   public static final DirectionProperty HORIZONTAL_FACING = BlockStateProperties.f_61374_;

   public ChunkLoaderBlock(Properties properties) {
      super(properties);
   }

   public void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{HORIZONTAL_FACING});
      super.m_7926_(builder);
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return context.m_43723_() != null && context.m_43723_().m_6144_()
         ? (BlockState)this.m_49966_().m_61124_(HORIZONTAL_FACING, context.m_8125_().m_122424_())
         : (BlockState)this.m_49966_().m_61124_(HORIZONTAL_FACING, context.m_8125_());
   }

   public Class<ChunkLoaderBlockEntity> getBlockEntityClass() {
      return ChunkLoaderBlockEntity.class;
   }

   public void m_6810_(BlockState state, Level worldIn, BlockPos pos, BlockState newState, boolean isMoving) {
      IBE.onRemove(state, worldIn, pos, newState);
   }

   public BlockEntityType<? extends ChunkLoaderBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ChunkLoaderBlockEntity>)ControlCraftBlockEntities.CHUNK_LOADER_BLOCKENTITY.get();
   }
}
