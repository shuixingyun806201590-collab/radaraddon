package com.verr1.controlcraft.content.blocks.kinetic.proxy;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class KineticProxyBlock extends DirectionalKineticBlock implements IBE<KineticProxyBlockEntity> {
   public static final String ID = "kinetic_proxy";

   public KineticProxyBlock(Properties properties) {
      super(properties);
   }

   public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
      return face == ((Direction)state.m_61143_(FACING)).m_122424_();
   }

   public Axis getRotationAxis(BlockState state) {
      return ((Direction)state.m_61143_(FACING)).m_122434_();
   }

   public Class<KineticProxyBlockEntity> getBlockEntityClass() {
      return KineticProxyBlockEntity.class;
   }

   public BlockEntityType<? extends KineticProxyBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends KineticProxyBlockEntity>)ControlCraftBlockEntities.KINETIC_PROXY_BLOCKENTITY.get();
   }
}
