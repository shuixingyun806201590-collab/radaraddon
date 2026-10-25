package com.verr1.controlcraft.content.blocks.motor;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.compact.vmod.CopyableMotor;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import com.verr1.controlcraft.utils.MinecraftUtils;
import javax.annotation.ParametersAreNonnullByDefault;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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

@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class KinematicJointMotorBlock
   extends DirectionalAxisKineticBlock
   implements IBE<KinematicJointMotorBlockEntity>,
   IWrenchable,
   ISignalAcceptor,
   CopyableMotor {
   public static final String ID = "constraint_joint";

   public KinematicJointMotorBlock(Properties p_49795_) {
      super(p_49795_);
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   @OnlyIn(Dist.CLIENT)
   protected void displayScreen(BlockPos pos) {
      ScreenOpener.open(GenericUIFactory.createKinematicMotorScreen(pos, ControlCraftBlocks.CONSTRAINT_JOINT_MOTOR_BLOCK.asStack()));
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return ControlCraftShapes.HALF_BOX_BASE.get((Direction)state.m_61143_(FACING));
   }

   public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
      return face.m_122434_() == MinecraftUtils.getVerticalDirection(state).m_122434_() || face == ((Direction)state.m_61143_(FACING)).m_122424_();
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

   public Class<KinematicJointMotorBlockEntity> getBlockEntityClass() {
      return KinematicJointMotorBlockEntity.class;
   }

   public BlockEntityType<? extends KinematicJointMotorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends KinematicJointMotorBlockEntity>)ControlCraftBlockEntities.CONSTRAINT_JOINT_MOTOR_BLOCKENTITY.get();
   }
}
