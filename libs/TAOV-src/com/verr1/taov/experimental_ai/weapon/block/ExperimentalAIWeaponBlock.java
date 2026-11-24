package com.verr1.taov.experimental_ai.weapon.block;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.foundation.api.common.ISignalHandler;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import com.verr1.taov.unstable.ai.ui.AIUIFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.index.CBCItems;
import rbasamoyai.createbigcannons.munitions.fuzes.FuzeItem;

public class ExperimentalAIWeaponBlock extends DirectionalBlock implements ScreenBlock, IBE<ExperimentalAIWeaponBlockEntity>, ISignalHandler {
   public static final String ID = "experimental_ai_weapon";

   public ExperimentalAIWeaponBlock(Properties properties) {
      super(properties.m_222994_());
   }

   public Class<ExperimentalAIWeaponBlockEntity> getBlockEntityClass() {
      return ExperimentalAIWeaponBlockEntity.class;
   }

   public BlockEntityType<? extends ExperimentalAIWeaponBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ExperimentalAIWeaponBlockEntity>)TaovAIBlockEntities.EXPERIMENTAL_AI_WEAPON.get();
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_52588_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      BlockState state = super.m_5573_(context);
      return state == null ? null : (BlockState)state.m_61124_(f_52588_, context.m_8125_().m_122424_());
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
         ItemStack handItem = player.m_21120_(handIn);
         if (handItem.m_41619_()) {
            return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
         } else if (handItem.m_41720_() instanceof FuzeItem) {
            if (!worldIn.f_46443_) {
               this.withBlockEntityDo(worldIn, pos, be -> be.setFuzeItem(handItem));
            }

            return InteractionResult.m_19078_(worldIn.f_46443_);
         } else if (handItem.m_41720_() == CBCItems.TRACER_TIP.get()) {
            if (!worldIn.f_46443_) {
               this.withBlockEntityDo(worldIn, pos, be -> be.setTracerItem(handItem));
            }

            return InteractionResult.m_19078_(worldIn.f_46443_);
         } else {
            return InteractionResult.PASS;
         }
      }
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public void accept(Level level, BlockState blockState, BlockPos blockPos, Direction direction, int signal) {
      this.withBlockEntityDo(level, blockPos, be -> be.onRedstoneUpdate(signal));
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos pos) {
      ScreenOpener.open(AIUIFactory.createExperimentalAIWeaponScreen(pos));
   }
}
