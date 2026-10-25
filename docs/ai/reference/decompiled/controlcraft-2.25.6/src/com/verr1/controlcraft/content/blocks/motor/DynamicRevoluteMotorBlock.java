package com.verr1.controlcraft.content.blocks.motor;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.compact.vmod.CopyableMotor;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class DynamicRevoluteMotorBlock extends DirectionalKineticBlock implements IBE<DynamicRevoluteMotorBlockEntity>, ISignalAcceptor, CopyableMotor {
   public static String ID = "servo";

   public DynamicRevoluteMotorBlock(Properties properties) {
      super(properties);
   }

   public Axis getRotationAxis(BlockState state) {
      return ((Direction)state.m_61143_(FACING)).m_122434_();
   }

   public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
      return ((Direction)state.m_61143_(FACING)).m_122424_() == face;
   }

   @OnlyIn(Dist.CLIENT)
   protected void displayScreen(BlockPos pos) {
      ScreenOpener.open(GenericUIFactory.createDynamicMotorScreen(pos, ControlCraftBlocks.SERVO_MOTOR_BLOCK.asStack()));
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.PASS;
      } else {
         if (player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && player.m_6144_()) {
            this.withBlockEntityDo(worldIn, pos, AbstractMotor::assemble);
         }

         return InteractionResult.PASS;
      }
   }

   @NotNull
   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return ControlCraftShapes.HALF_BOX_BASE.get((Direction)state.m_61143_(FACING));
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)this.m_49966_().m_61124_(FACING, context.m_43719_());
   }

   public Class<DynamicRevoluteMotorBlockEntity> getBlockEntityClass() {
      return DynamicRevoluteMotorBlockEntity.class;
   }

   public BlockEntityType<? extends DynamicRevoluteMotorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends DynamicRevoluteMotorBlockEntity>)ControlCraftBlockEntities.SERVO_MOTOR_BLOCKENTITY.get();
   }
}
