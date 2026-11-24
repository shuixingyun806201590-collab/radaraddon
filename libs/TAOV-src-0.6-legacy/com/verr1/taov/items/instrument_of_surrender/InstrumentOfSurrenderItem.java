package com.verr1.taov.items.instrument_of_surrender;

import com.verr1.taov.Config;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Team;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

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
         Optional<TaovBattleData> battle = TaovBattleUtils.getBattleAt((ServerLevel)level, player.m_20182_());
         List<ServerShip> shipsAround = TaovAISpawningUtils.getAIShipsAround((ServerLevel)level, player.m_20182_(), 1200.0);
         if (battle.isPresent()) {
            TaovBattleData battleData = battle.get();

            for (ServerShip ship : shipsAround) {
               AIBlockNetwork network = AIBlockNetwork.get(ship);
               if (network != null) {
                  AIVehicleBlackboard vehicleInfo = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                  if (vehicleInfo != null && vehicleInfo.isInBattle && vehicleInfo.battle == battleData.pos.m_121878_()) {
                     AIServer.MANAGER.discard(ship.getId());
                     battleData.progress -= 0.5;
                  }
               }
            }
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

         Team team = player.m_5647_();
         if (team != null) {
            List<ServerPlayer> allPlayers = TaovTeamUtils.getOnlinePlayersInTeam(level.m_7654_(), TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
            allPlayers.forEach(p -> p.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SURRENDER_EFFECT.get(), 7200, 0, false, false)));
         } else {
            player.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SURRENDER_EFFECT.get(), 7200, 0, false, false));
         }

         TaovPlayerStatsStorage playerDataStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         TaovPlayerStatsData playerData = playerDataStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
         if (playerData.reputation < (Double)Config.REPUTATION_THRESHOLD.get()) {
            return InteractionResultHolder.m_19098_(player.m_21120_(hand));
         } else {
            playerDataStorage.reduceReputation(TaovTeamUtils.getPlayerDataKey((ServerPlayer)player), 0.1 * Math.random());
            playerDataStorage.m_77762_();
            player.m_213846_(Component.m_237115_("message.taov_core.instrument_of_surrender.surrendered"));
            player.m_21120_(hand).m_41774_(1);
            return InteractionResultHolder.m_19090_(player.m_21120_(hand));
         }
      }
   }
}
