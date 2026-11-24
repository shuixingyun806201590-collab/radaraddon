package com.verr1.taov.experimental_ai;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import com.verr1.taov.unstable.ai.ui.AIUIFactory;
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

public class ExperimentalAIAirBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<AiAirBlockEntity> {
   public static final String ID = "experimental_ai_air";

   public ExperimentalAIAirBlock(Properties properties) {
      super(properties);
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
      return !player.m_7500_() ? InteractionResult.PASS : ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
   }

   public Class<AiAirBlockEntity> getBlockEntityClass() {
      return AiAirBlockEntity.class;
   }

   public BlockEntityType<? extends AiAirBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AiAirBlockEntity>)TaovAIBlockEntities.EXPERIMENTAL_AI_AIR.get();
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      BlockState state = super.m_5573_(context);
      return state == null ? null : (BlockState)state.m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos pos) {
      ScreenOpener.open(AIUIFactory.createExperimentalAIAirScreen(pos));
   }
}
