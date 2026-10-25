package com.verr1.controlcraft.content.blocks.transmitter;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class PeripheralProxyBlock extends DirectionalBlock implements IBE<PeripheralProxyBlockEntity> {
   public static final String ID = "transmitter";

   public PeripheralProxyBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_52588_});
      super.m_7926_(builder);
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)this.m_49966_().m_61124_(f_52588_, context.m_43719_());
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return ControlCraftShapes.HALF_BOX_BASE.get((Direction)state.m_61143_(f_52588_));
   }

   public Class<PeripheralProxyBlockEntity> getBlockEntityClass() {
      return PeripheralProxyBlockEntity.class;
   }

   public BlockEntityType<? extends PeripheralProxyBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends PeripheralProxyBlockEntity>)ControlCraftBlockEntities.TRANSMITTER_BLOCKENTITY.get();
   }
}
