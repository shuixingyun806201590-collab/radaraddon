package com.verr1.controlcraft.content.blocks.terminal;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TerminalBlock extends DirectionalKineticBlock implements IBE<TerminalBlockEntity>, IWrenchable {
   public static final String ID = "terminal";
   public static final BooleanProperty HALF = BooleanProperty.m_61465_("half");

   public TerminalBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{HALF});
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter p_60556_, BlockPos p_60557_, CollisionContext p_60558_) {
      return state.m_61143_(HALF) ? ControlCraftShapes.HALF_BOX_BASE.get((Direction)state.m_61143_(FACING)) : Shapes.m_83144_();
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      if (!worldIn.f_46443_) {
         ;
      }
   }

   public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
      if (context.m_43725_().f_46443_) {
         return InteractionResult.PASS;
      } else {
         context.m_43725_().m_7731_(context.m_8083_(), (BlockState)state.m_61124_(HALF, !(Boolean)state.m_61143_(HALF)), 3);
         return InteractionResult.SUCCESS;
      }
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_) {
         return InteractionResult.PASS;
      } else {
         if (player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && handIn.equals(InteractionHand.MAIN_HAND)) {
            this.withBlockEntityDo(worldIn, pos, t -> t.openScreen(player));
         }

         return InteractionResult.PASS;
      }
   }

   public Axis getRotationAxis(BlockState state) {
      return null;
   }

   public Class<TerminalBlockEntity> getBlockEntityClass() {
      return TerminalBlockEntity.class;
   }

   public BlockEntityType<? extends TerminalBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends TerminalBlockEntity>)ControlCraftBlockEntities.TERMINAL_BLOCKENTITY.get();
   }
}
