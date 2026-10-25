package com.verr1.controlcraft.content.blocks.propeller;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

public class PropellerControllerBlock extends DirectionalKineticBlock implements IBE<PropellerControllerBlockEntity>, ISignalAcceptor {
   public static final String ID = "propeller_controller";

   public PropellerControllerBlock(Properties properties) {
      super(properties);
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(GenericUIFactory.createPropellerControllerScreen(p));
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      Direction face = context.m_43719_();
      if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
         face = face.m_122424_();
      }

      return (BlockState)this.m_49966_().m_61124_(FACING, face);
   }

   public Class<PropellerControllerBlockEntity> getBlockEntityClass() {
      return PropellerControllerBlockEntity.class;
   }

   public BlockEntityType<? extends PropellerControllerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends PropellerControllerBlockEntity>)ControlCraftBlockEntities.PROPELLER_CONTROLLER_BLOCKENTITY.get();
   }

   public Axis getRotationAxis(BlockState state) {
      return ((Direction)state.m_61143_(FACING)).m_122434_();
   }

   public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
      return face == ((Direction)state.m_61143_(FACING)).m_122424_();
   }
}
