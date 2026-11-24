package com.verr1.taov.blocks.island_buildings.trade_center;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffeTransfer;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

public class TradeCenterBlock extends HorizontalDirectionalBlock implements IBE<TradeCenterBlockEntity> {
   public static final String ID = "trade_center";

   public TradeCenterBlock(Properties p_52591_) {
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
      super.m_6227_(state, level, pos, player, handIn, hit);
      if (!level.f_46443_ && this.getBlockEntity(level, pos) instanceof TradeCenterBlockEntity hbe) {
         TaovPlayerStatsStorage statsStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         String teamKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
         if (!hbe.eligibleToOpen(teamKey)) {
            player.m_213846_(Component.m_237115_("message.taov_core.trade_center.open_fail"));
            return InteractionResult.PASS;
         } else {
            hbe.refreshOffers();
            TaovPlayerStatsData playerData = statsStorage.getOrCreate(teamKey);
            if (playerData.playerLevel == 0) {
               statsStorage.upgradeLevel(teamKey);
               statsStorage.m_77762_();
            }

            HarborShopOffeTransfer transfer = hbe.getAvailableOffers(playerData, teamKey);
            WorldPeriodicalProperties worldProperties = TaovWorldStatsStorage.get((ServerLevel)level).getOrCreate(0L).worldPeriodicalProperties;
            FactionPreference factionPreference = FactionPreference.NOTHING;
            Optional<TaovFactionData> allyOpt = TaovIslandUtils.getTeamAlliedFaction((ServerPlayer)player, (ServerLevel)level);
            if (allyOpt.isPresent()) {
               factionPreference = allyOpt.get().factionPreference;
            }

            TaovNetworks.openTradeCenterTo(
               (ServerPlayer)player, pos, playerData.reputation, transfer.offers, transfer.index, worldProperties, factionPreference
            );
            level.m_5594_(null, pos, SoundEvents.f_12509_, SoundSource.BLOCKS, 1.0F, 1.0F);
            return InteractionResult.SUCCESS;
         }
      } else {
         return InteractionResult.SUCCESS;
      }
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6810_(BlockState oldState, Level level, BlockPos pos, BlockState newState, boolean p_60519_) {
      if (level.m_7702_(pos) instanceof TaovIslandBuildingBase ibb) {
         ibb.removeBuilding();
      }

      super.m_6810_(oldState, level, pos, newState, p_60519_);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<TradeCenterBlockEntity> getBlockEntityClass() {
      return TradeCenterBlockEntity.class;
   }

   public BlockEntityType<? extends TradeCenterBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends TradeCenterBlockEntity>)TaovMainBlockEntities.TRADE_CENTER.get();
   }
}
