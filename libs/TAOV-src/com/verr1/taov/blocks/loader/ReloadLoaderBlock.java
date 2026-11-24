package com.verr1.taov.blocks.loader;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.compact.vmod.ICopyableReloadLoader;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ReloadLoaderBlock extends HorizontalDirectionalBlock implements IBE<ReloadLoaderBlockEntity>, ICopyableReloadLoader {
   public static final String ID = "reload_loader";

   public ReloadLoaderBlock(Properties properties) {
      super(properties);
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level level,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      if (handIn != InteractionHand.MAIN_HAND) {
         return InteractionResult.PASS;
      } else if (player.m_6144_()) {
         if (level.f_46443_) {
            return InteractionResult.SUCCESS;
         } else {
            this.withBlockEntityDo(level, pos, be -> {
               be.cycleModes();
               player.m_213846_(Component.m_237113_(be.selectionModeSummary()));
            });
            return InteractionResult.SUCCESS;
         }
      } else if (!player.m_21120_(handIn).m_41619_()) {
         return InteractionResult.PASS;
      } else if (level.f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         this.withBlockEntityDo(level, pos, be -> {
            if (player instanceof ServerPlayer serverPlayer) {
               be.openScreen(serverPlayer);
            }
         });
         return InteractionResult.SUCCESS;
      }
   }

   public void m_6810_(@NotNull BlockState state, @NotNull Level world, @NotNull BlockPos pos, @NotNull BlockState newState, boolean isMoving) {
      if (!state.m_60713_(newState.m_60734_())) {
         this.withBlockEntityDo(world, pos, IInventoryHolder::dropInventory);
      }

      super.m_6810_(state, world, pos, newState, isMoving);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<ReloadLoaderBlockEntity> getBlockEntityClass() {
      return ReloadLoaderBlockEntity.class;
   }

   public BlockEntityType<? extends ReloadLoaderBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ReloadLoaderBlockEntity>)TaovMainBlockEntities.RELOAD_LOADER.get();
   }
}
