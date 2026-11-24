package com.verr1.taov.blocks.anti_boarding_block;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class AntiBoardingBlock extends DirectionalBlock implements ScreenBlock, IBE<AntiBoardingBlockEntity> {
   public static final String ID = "anti_boarding_block";

   public AntiBoardingBlock(Properties p_52591_) {
      super(p_52591_);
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

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_52588_});
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
   }

   public Class<AntiBoardingBlockEntity> getBlockEntityClass() {
      return AntiBoardingBlockEntity.class;
   }

   public BlockEntityType<? extends AntiBoardingBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AntiBoardingBlockEntity>)TaovAIBlockEntities.ANTI_BOARDING_BLOCK.get();
   }
}
