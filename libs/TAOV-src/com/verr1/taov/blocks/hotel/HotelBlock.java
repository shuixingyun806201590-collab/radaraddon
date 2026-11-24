package com.verr1.taov.blocks.hotel;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.network.TaovNetworks;
import net.minecraft.core.BlockPos;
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

public class HotelBlock extends HorizontalDirectionalBlock implements IBE<HotelBlockEntity> {
   public static final String ID = "hotel";

   public HotelBlock(Properties p_52591_) {
      super(p_52591_);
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
      if (!level.f_46443_ && this.getBlockEntity(level, pos) instanceof HotelBlockEntity hbe) {
         if (!hbe.isOnShip()) {
            TaovNetworks.openHotelTo((ServerPlayer)player, pos, hbe.rooms, hbe.getScreenTransfer());
         }

         return InteractionResult.SUCCESS;
      } else {
         return super.m_6227_(state, level, pos, player, handIn, hit);
      }
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6810_(BlockState oldState, Level level, BlockPos pos, BlockState newState, boolean p_60519_) {
      if (this.getBlockEntity(level, pos) instanceof HotelBlockEntity hbe) {
         hbe.onHotelRemove();
      }

      super.m_6810_(oldState, level, pos, newState, p_60519_);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<HotelBlockEntity> getBlockEntityClass() {
      return HotelBlockEntity.class;
   }

   public BlockEntityType<? extends HotelBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends HotelBlockEntity>)TaovMainBlockEntities.HOTEL.get();
   }
}
