package com.verr1.taov.blocks.ai_manager;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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

public class AIManagerBlock extends DirectionalBlock implements ScreenBlock, IBE<AIManagerBlockEntity> {
   public static final String ID = "ai_manager";

   public AIManagerBlock(Properties p_52591_) {
      super(p_52591_.m_60913_(-1.0F, 36000.0F));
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
      if (!player.m_7500_()) {
         return InteractionResult.PASS;
      } else {
         if (worldIn.m_7702_(pos) instanceof AIManagerBlockEntity ambe) {
            ItemStack stack = player.m_21120_(handIn);
            if (!stack.m_41619_() && hit.m_82434_() == Direction.UP) {
               ambe.insertStack(stack.m_41777_());
               return InteractionResult.SUCCESS;
            }
         }

         return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
      }
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_52588_});
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createAIManagerScreen(p));
   }

   public Class<AIManagerBlockEntity> getBlockEntityClass() {
      return AIManagerBlockEntity.class;
   }

   public BlockEntityType<? extends AIManagerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AIManagerBlockEntity>)TaovAIBlockEntities.AI_MANAGER.get();
   }
}
