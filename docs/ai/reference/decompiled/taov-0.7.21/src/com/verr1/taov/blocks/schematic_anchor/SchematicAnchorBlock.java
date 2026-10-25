package com.verr1.taov.blocks.schematic_anchor;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.simibubi.create.foundation.utility.Iterate;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SchematicAnchorBlock extends HorizontalDirectionalBlock implements IBE<SchematicAnchorBlockEntity>, ScreenBlock {
   public static final String ID = "schematic_anchor";

   public SchematicAnchorBlock(Properties properties) {
      super(properties.m_155956_(128.0F));
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   public Direction getPreferredHorizontalFacing(BlockPlaceContext context) {
      Direction prefferedSide = null;

      for (Direction side : Iterate.horizontalDirections) {
         BlockState blockState = context.m_43725_().m_8055_(context.m_8083_().m_121945_(side));
         if (blockState.m_60734_() instanceof IRotate
            && ((IRotate)blockState.m_60734_()).hasShaftTowards(context.m_43725_(), context.m_8083_().m_121945_(side), blockState, side.m_122424_())) {
            if (prefferedSide != null && prefferedSide.m_122434_() != side.m_122434_()) {
               prefferedSide = null;
               break;
            }

            prefferedSide = side;
         }
      }

      return prefferedSide;
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level worldIn,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
   }

   @Nullable
   public BlockState m_5573_(@NotNull BlockPlaceContext context) {
      Direction facing = this.getPreferredHorizontalFacing(context);
      return (BlockState)this.m_49966_().m_61124_(f_54117_, facing == null ? Direction.SOUTH : facing);
   }

   public void m_6810_(@NotNull BlockState state, @NotNull Level world, @NotNull BlockPos blockPos, @NotNull BlockState state1, boolean p_60519_) {
      this.withBlockEntityDo(world, blockPos, IInventoryHolder::dropInventory);
      super.m_6810_(state, world, blockPos, state1, p_60519_);
   }

   public Class<SchematicAnchorBlockEntity> getBlockEntityClass() {
      return SchematicAnchorBlockEntity.class;
   }

   public BlockEntityType<? extends SchematicAnchorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SchematicAnchorBlockEntity>)TaovMainBlockEntities.SCHEMATIC_ANCHOR.get();
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createSchematicAnchorScreen(p));
   }
}
