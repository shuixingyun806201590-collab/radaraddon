package com.verr1.taov.blocks.cannon_control.auto_player_cannon;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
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

public class AutoPlayerCannonControllerBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<AutoPlayerCannonControllerBlockEntity> {
   public static final String ID = "auto_player_cannon_controller";

   public AutoPlayerCannonControllerBlock(Properties p_54120_) {
      super(p_54120_);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createAutomaticCannonControllerScreen(p));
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

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public Class<AutoPlayerCannonControllerBlockEntity> getBlockEntityClass() {
      return AutoPlayerCannonControllerBlockEntity.class;
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public BlockEntityType<? extends AutoPlayerCannonControllerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AutoPlayerCannonControllerBlockEntity>)TaovMainBlockEntities.AUTO_PLAYER_CANNON_CONTROLLER.get();
   }
}
