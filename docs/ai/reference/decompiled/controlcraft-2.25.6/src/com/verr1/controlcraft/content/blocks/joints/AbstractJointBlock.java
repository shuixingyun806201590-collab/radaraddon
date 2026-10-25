package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.operatable.IAdjustableJoint;
import com.verr1.controlcraft.foundation.api.operatable.IFlippableJoint;
import com.verr1.controlcraft.foundation.type.JointLevel;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class AbstractJointBlock extends DirectionalAxisKineticBlock implements IWrenchable {
   public static final EnumProperty<JointLevel> LEVEL = EnumProperty.m_61587_("joint_level", JointLevel.class);
   public static final BooleanProperty FLIPPED = BooleanProperty.m_61465_("joint_direction_flipped");

   public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
      return false;
   }

   public AbstractJointBlock(Properties properties) {
      super(properties);
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return ControlCraftShapes.FLAT_BASE.get((Direction)state.m_61143_(FACING));
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)((BlockState)this.m_49966_().m_61124_(FACING, context.m_43719_())).m_61124_(LEVEL, JointLevel.FULL);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{LEVEL});
   }

   public InteractionResult onWrenched(BlockState state, UseOnContext context) {
      if (context.m_43725_() instanceof ServerLevel level) {
         BlockEntityGetter.getLevelBlockEntityAt(level, context.m_8083_(), AbstractJointBlockEntity.class).ifPresent(IAdjustableJoint::adjust);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.SUCCESS;
      }
   }

   public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
      if (context.m_43725_().f_46443_) {
         return InteractionResult.SUCCESS;
      } else if (context.m_43719_() != state.m_61143_(FACING)) {
         return InteractionResult.FAIL;
      } else {
         if ((Boolean)state.m_61143_(FLIPPED)) {
            super.onWrenched(state, context);
         }

         BlockEntityGetter.getLevelBlockEntityAt((ServerLevel)context.m_43725_(), context.m_8083_(), RevoluteJointBlockEntity.class)
            .ifPresent(IFlippableJoint::flip);
         return InteractionResult.PASS;
      }
   }
}
