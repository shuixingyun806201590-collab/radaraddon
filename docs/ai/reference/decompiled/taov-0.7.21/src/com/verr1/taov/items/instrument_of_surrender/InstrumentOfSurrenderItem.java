package com.verr1.taov.items.instrument_of_surrender;

import com.verr1.taov.Config;
import com.verr1.taov.blocks.wharf.WharfBlockEntity;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Team;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class InstrumentOfSurrenderItem extends Item {
   public InstrumentOfSurrenderItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         this.surrender(level, player, hand);
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      }
   }

   public boolean surrender(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return false;
      } else {
         Optional<TaovBattleData> battle = TaovBattleUtils.getBattleAt((ServerLevel)level, player.m_20182_());
         List<ServerShip> shipsAround = TaovAISpawningUtils.getAIShipsAround((ServerLevel)level, player.m_20182_(), 1500.0);
         if (battle.isPresent()) {
            TaovBattleData battleData = battle.get();
            battleData.progress -= 0.5;

            for (ServerShip ship : shipsAround) {
               AIBlockNetwork network = AIBlockNetwork.get(ship);
               if (network != null) {
                  AIVehicleBlackboard vehicleInfo = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  if (vehicleInfo != null && vehicleInfo.isInBattle && vehicleInfo.battle == battleData.pos.m_121878_()) {
                     AIServer.MANAGER.discard(ship.getId());
                     battleData.progress -= 0.25;
                  }
               }
            }

            TaovBattleUtils.removeBattle(battleData, (ServerLevel)level, TaovBattleStorage.get((ServerLevel)level));
         } else {
            for (ServerShip shipx : shipsAround) {
               AIBlockNetwork network = AIBlockNetwork.get(shipx);
               if (network == null) {
                  AIServer.MANAGER.discard(shipx.getId());
               } else {
                  AIVehicleBlackboard vehicleInfo = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  if (vehicleInfo == null) {
                     AIServer.MANAGER.discard(shipx.getId());
                  } else if (!vehicleInfo.isInBattle) {
                     AIServer.MANAGER.discard(shipx.getId());
                  }
               }
            }
         }

         String teamKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
         Team team = player.m_5647_();
         if (team != null) {
            List<ServerPlayer> allPlayers = TaovTeamUtils.getOnlinePlayersInTeam(level.m_7654_(), teamKey);
            allPlayers.forEach(p -> p.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SURRENDER_EFFECT.get(), 12000, 0, false, false)));
         } else {
            player.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SURRENDER_EFFECT.get(), 12000, 0, false, false));
         }

         TaovPlayerStatsStorage playerDataStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         TaovPlayerStatsData playerData = playerDataStorage.getOrCreate(teamKey);
         player.m_21120_(hand).m_41774_(1);
         if (playerData.reputation < (Double)Config.REPUTATION_THRESHOLD.get()) {
            return true;
         } else {
            TaovWorldStatsStorage.get((ServerLevel)level).addNews(NewsEntry.playerSurrender((ServerPlayer)player, 0.2), 0.6, 0.1);
            playerDataStorage.reduceReputation(teamKey, 0.1 * Math.random());
            playerDataStorage.m_77762_();
            player.m_213846_(Component.m_237115_("message.taov_core.instrument_of_surrender.surrendered"));
            return true;
         }
      }
   }

   public void teleportBack(Level level, BlockPos pos, ServerPlayer player) {
      if (!level.m_5776_()) {
         ServerLevel serverLevel = (ServerLevel)level;
         ServerShip ship = VSGameUtilsKt.getShipManagingPos(serverLevel, pos);
         if (ship != null) {
            long id = ship.getId();
            TaovTeamShipsStorage shipsStorage = TaovTeamShipsStorage.get((ServerLevel)level);
            TaovTeamShipsData shipData = shipsStorage.get(id);
            if (shipData != null) {
               if (shipData.hasHarbor) {
                  if (serverLevel.m_7702_(shipData.harborPos) instanceof WharfBlockEntity wbe) {
                     wbe.teleportShipBack(ship);
                  }
               }
            }
         }
      }
   }

   public InteractionResult m_6225_(UseOnContext context) {
      super.m_6225_(context);
      if (this.surrender(context.m_43725_(), context.m_43723_(), context.m_43724_())) {
         this.teleportBack(context.m_43725_(), context.m_8083_(), (ServerPlayer)context.m_43723_());
      }

      return InteractionResult.SUCCESS;
   }
}
