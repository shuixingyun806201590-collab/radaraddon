package com.verr1.taov.blocks.ai_air;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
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

public class AIAirBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<AIAirBlockEntity> {
   public static final String ID = "ai_air";

   public AIAirBlock(Properties p_54120_) {
      super(p_54120_);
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

   public Class<AIAirBlockEntity> getBlockEntityClass() {
      return AIAirBlockEntity.class;
   }

   public BlockEntityType<? extends AIAirBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AIAirBlockEntity>)TaovAIBlockEntities.AI_AIR.get();
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createAIAir(p));
   }
}
