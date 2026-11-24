package com.verr1.taov.util;

import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BarrackBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.unstable.AIServer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class TaovBattleUtils {
   public static void updateDestruction(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level) {
      TaovTeamStatsUtils.updateTeamBattleStats(data, destruction, level);
      if (!data.isInBattle) {
         if (!data.contribution.isEmpty()) {
         }
      } else {
         TaovBattleStorage storage = TaovBattleStorage.get(level);
         TaovBattleData battle = storage.get(data.battle);
         if (battle != null) {
            double deltaProgress = (double)data.strength / (double)battle.strength;
            if (destruction.equals(AIDestroyType.TIME_OUT)) {
               deltaProgress *= 1.0 - 1.5 * data.hpRemain;
            } else if (destruction.equals(AIDestroyType.OUT_OF_RANGE)) {
               deltaProgress *= 0.8 - 1.8 * data.hpRemain;
            }

            battle.progress += deltaProgress;
            BlockPos battlePos = battle.pos;
            AABB battleBox = AABB.m_165882_(
               new Vec3((double)battlePos.m_123341_(), (double)battlePos.m_123342_(), (double)battlePos.m_123343_()),
               (double)battle.range,
               (double)(battle.range / 2),
               (double)battle.range
            );
            Component progressMessage = Component.m_237110_("message.taov_core.battle.progress", new Object[]{String.format("%.2f", battle.progress)});
            sendMessageToPlayersInAABB(level, progressMessage, battleBox);
            if (!data.contribution.isEmpty() && deltaProgress > 0.0) {
               Map<String, Double> percentageContributions = percentageContribution(data);

               for (Entry<String, Double> percentageContribution : percentageContributions.entrySet()) {
                  battle.battleContributions.put(percentageContribution.getKey(), percentageContribution.getValue() * (double)data.strength);
               }
            }

            if (data.hasBelonging) {
               TaovIslandStatsData island = TaovIslandStatsStorage.get(level).get(data.belongs);
               if (island != null && destruction.equals(AIDestroyType.NO_MASS) && data.isElite) {
                  removeShipInIsland(data, island);
               }
            }

            if (checkBattleCompleted(battle)) {
               onBattleComplete(battle, level);
               storage.remove(battle.pos.m_121878_());
            }

            storage.m_77762_();
         }
      }
   }

   public static boolean removeShipInIsland(AIVehicleBlackboard data, TaovIslandStatsData island) {
      for (HarborBuildingData harbor : TaovIslandUtils.getBuildingsByType(TaovIslandUtils.collectBuildings(island), BuildingType.HARBOR)) {
         boolean shouldRemove = false;
         int removeIndex = 0;

         for (IslandShipdockUnit ship : harbor.harbor) {
            if (ship.namespace.equals(data.namespace) && ship.name.equals(data.name)) {
               shouldRemove = true;
               break;
            }

            removeIndex++;
         }

         if (shouldRemove) {
            harbor.harbor.remove(removeIndex);
            return true;
         }
      }

      return false;
   }

   public static boolean checkBattleCompleted(TaovBattleData data) {
      return data.timeLeft < 0 ? true : Math.abs(data.progress) > 1.0;
   }

   public static void onBattleComplete(TaovBattleData battle, ServerLevel level) {
      double progress = battle.progress;
      if (battle.withIsland) {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData island = islandStorage.get(battle.island);
         if (island == null) {
            return;
         }

         BlockPos battlePos = battle.pos;
         AABB battleBox = AABB.m_165882_(
            new Vec3((double)battlePos.m_123341_(), (double)battlePos.m_123342_(), (double)battlePos.m_123343_()),
            (double)battle.range,
            (double)(battle.range / 2),
            (double)battle.range
         );
         if (progress > 0.3) {
            int indemnity = (int)(progress * Math.min((double)island.properties.vault * 0.5, 5000.0));
            island.properties.vault -= indemnity;
            int islandLevel = island.properties.islandLevel;
            int lootCount = (int)(progress * (double)battle.strength / (double)islandLevel / 1.6);
            double totalContribution = battle.battleContributions.values().stream().mapToDouble(Double::doubleValue).sum();
            TaovTeamVaultStorage teamStorage = TaovTeamVaultStorage.get(level);

            for (Entry<String, Double> contribution : battle.battleContributions.entrySet()) {
               double percentage = contribution.getValue() / totalContribution;
               TaovTeamVaultData teamData = teamStorage.getOrCreate(contribution.getKey());
               teamData.vault += (int)(percentage * (double)indemnity);
               String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + islandLevel;
               teamData.loots.merge(lootLocation, (int)(percentage * (double)lootCount), Integer::sum);
            }

            if (progress > 0.6) {
               if (islandLevel > 3) {
                  island.properties.islandLevel--;
                  island.properties.progress = 0.0;
                  island.properties.food -= 0.75;
               }

               if (island.attributes.aggressiveness > 0.3) {
                  island.attributes.aggressiveness = island.attributes.aggressiveness - Math.random() * 0.1;
               }

               island.properties.development *= 0.75;

               for (BuildingData building : TaovIslandUtils.collectBuildings(island)) {
                  if (building.level > 3) {
                     building.level--;
                     building.progress = 0.0;
                  }
               }

               Component islandPenaltyMessage = Component.m_237110_(
                  "message.taov_core.battle.island_penalty", new Object[]{TaovNameUtils.getDisplayName(island.name, island.second_name)}
               );
               sendMessageToPlayersInAABB(level, islandPenaltyMessage, battleBox);
            }

            Component victoryMessage = Component.m_237110_(
               "message.taov_core.battle.victory", new Object[]{TaovNameUtils.getDisplayName(island.name, island.second_name)}
            );
            sendMessageToPlayersInAABB(level, victoryMessage, battleBox);
            teamStorage.m_77762_();
         } else if (!(progress < -0.2)) {
            Component neutralMessage = Component.m_237110_(
               "message.taov_core.battle.neutral", new Object[]{TaovNameUtils.getDisplayName(island.name, island.second_name)}
            );
            level.m_7654_().m_6846_().m_11314_().forEach(player -> player.m_213846_(neutralMessage));
         } else {
            island.properties.progress += -progress;
            List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);

            for (BarrackBuildingData barrack : TaovIslandUtils.getBuildingsByType(buildings, BuildingType.BARRACK)) {
               TaovIslandUtils.stepAndUpgradeBuilding(barrack, Math.max(-progress * 1.5, 0.5));
            }

            for (BuildingData buildingx : buildings) {
               buildingx.progress += -progress * 0.5;
            }

            island.properties.development *= 1.15;
            island.properties.vault = island.properties.vault + (int)(-progress * (double)island.properties.islandLevel * 500.0);
            island.properties.food = island.properties.food + (double)island.properties.islandLevel * 0.3;
            if (island.attributes.aggressiveness < 0.85) {
               island.attributes.aggressiveness = island.attributes.aggressiveness + Math.random() * 0.04 + 0.1;
            }

            Component defeatMessage = Component.m_237110_(
               "message.taov_core.battle.defeat", new Object[]{TaovNameUtils.getDisplayName(island.name, island.second_name)}
            );
            sendMessageToPlayersInAABB(level, defeatMessage, battleBox);
         }

         island.status = IslandStatus.RECONCILING;
         island.properties.friendliness = 0.5;
         island.timeLeft = 20;
         islandStorage.m_77762_();
         removeShipsInBattle(battle);
         grantPlayerProtectionAfterBattle(battle, level);
      }
   }

   public static AABB getBattleAABB(TaovBattleData battleData) {
      BlockPos center = battleData.pos;
      int range = battleData.range;
      return new AABB(
         (double)(center.m_123341_() - range),
         (double)(center.m_123342_() - 100),
         (double)(center.m_123343_() - range),
         (double)(center.m_123341_() + range),
         (double)(center.m_123342_() + 300),
         (double)(center.m_123343_() + range)
      );
   }

   public static void removeShipsInBattle(TaovBattleData battleData) {
      Optional<ServerShip> ships = AIServer.MANAGER.getShipIntersecting(getBattleAABB(battleData));
      if (!ships.isEmpty()) {
         for (long shipId : ships.stream().map(Ship::getId).toList()) {
            AIServer.MANAGER.discard(shipId);
         }
      }
   }

   public static void grantPlayerProtectionAfterBattle(TaovBattleData battleData, ServerLevel level) {
      for (ServerPlayer player : level.m_45976_(ServerPlayer.class, getBattleAABB(battleData))) {
         player.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SHIP_PROTECTION_EFFECT.get(), 18000, 0, false, false));
      }
   }

   public static void addFriendliness(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level) {
      if (data.hasBelonging) {
         if (destruction.equals(AIDestroyType.NO_MASS) || !(data.hpRemain > 0.3)) {
            TaovIslandStatsData island = TaovIslandStatsStorage.get(level).get(data.belongs);
            island.properties.friendliness = island.properties.friendliness + 3.0E-4 * (double)data.strength;
            if (island.properties.friendliness < 0.0) {
               island.properties.friendliness = 0.0;
            }
         }
      }
   }

   public static Map<String, Double> percentageContribution(AIVehicleBlackboard data) {
      Map<String, Double> percentageContribution = new HashMap<>();
      if (!data.contribution.isEmpty()) {
         double sumMass = data.contribution.values().stream().mapToDouble(Double::doubleValue).sum();

         for (Entry<String, Double> entry : data.contribution.entrySet()) {
            double contribution = entry.getValue() / sumMass;
            percentageContribution.put(entry.getKey(), contribution);
         }
      }

      return percentageContribution;
   }

   public static Optional<TaovBattleData> getBattleAt(ServerLevel level, BlockPos pos) {
      TaovBattleStorage storage = TaovBattleStorage.get(level);
      Long2ObjectOpenHashMap<TaovBattleData> map = storage.getMap();
      long closestKey = 0L;
      boolean found = false;
      int bestDist = 5000;
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<TaovBattleData> e = (it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<TaovBattleData>)var8.next();
         long key = e.getLongKey();
         TaovBattleData battle = (TaovBattleData)e.getValue();
         int dist = TaovIslandUtils.distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < bestDist && dist < battle.range) {
            bestDist = dist;
            closestKey = key;
            found = true;
         }
      }

      return found ? Optional.ofNullable((TaovBattleData)map.get(closestKey)) : Optional.empty();
   }

   public static Optional<TaovBattleData> getBattleAt(ServerLevel level, Vec3 pos) {
      BlockPos blockPos = new BlockPos((int)pos.f_82479_, (int)pos.f_82480_, (int)pos.f_82481_);
      return getBattleAt(level, blockPos);
   }

   public static Optional<BlockPos> findNavalBattlePoint(BlockPos pos, int baseRange, ServerLevel level) {
      for (int i = 0; i < 5; i++) {
         BlockPos result = rollBlockPosForBattle(pos, baseRange);
         if (TaovAISpawningUtils.checkInBiome(BiomeTags.f_207603_, result, level)) {
            return Optional.of(result);
         }
      }

      return Optional.empty();
   }

   public static BlockPos rollBlockPosForBattle(BlockPos center, int baseRange) {
      int dist = (int)((Math.random() + 0.5) * (double)baseRange);
      double theta = Math.random() * Math.PI * 2.0;
      return new BlockPos(
         center.m_123341_() + (int)((double)dist * Math.cos(theta)), center.m_123342_(), center.m_123343_() + (int)((double)dist * Math.sin(theta))
      );
   }

   public static void sendMessageToPlayersInAABB(ServerLevel level, Component message, AABB box) {
      level.m_45976_(ServerPlayer.class, box).forEach(player -> player.m_213846_(message));
   }
}
