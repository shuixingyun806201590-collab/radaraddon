package com.verr1.controlcraft.content.blocks.flap;

import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class FlapBearingBlock extends BearingBlock implements IBE<FlapBearingBlockEntity>, ISignalAcceptor {
   public static final String ID = "wing_controller";

   public FlapBearingBlock(Properties properties) {
      super(properties);
   }

   public Axis getRotationAxis(BlockState state) {
      return null;
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(GenericUIFactory.createFlapBearingScreen(p));
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return Shapes.m_83144_();
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (hit.m_82434_() != state.m_61143_(FACING)) {
         if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
            this.displayScreen(pos);
         }

         return InteractionResult.SUCCESS;
      } else if (!player.m_36326_()) {
         return InteractionResult.FAIL;
      } else if (player.m_6144_()) {
         return InteractionResult.FAIL;
      } else if (player.m_21120_(handIn).m_41619_()) {
         if (worldIn.f_46443_) {
            return InteractionResult.SUCCESS;
         } else {
            this.withBlockEntityDo(worldIn, pos, be -> {
               if (!be.running) {
                  be.assemble();
               } else {
                  be.disassemble();
               }
            });
            return InteractionResult.SUCCESS;
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   public Class<FlapBearingBlockEntity> getBlockEntityClass() {
      return FlapBearingBlockEntity.class;
   }

   public BlockEntityType<? extends FlapBearingBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends FlapBearingBlockEntity>)ControlCraftBlockEntities.WING_CONTROLLER_BLOCKENTITY.get();
   }
}
