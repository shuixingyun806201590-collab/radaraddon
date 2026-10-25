package com.verr1.taov.util;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.battles.battle_consequences.AbstractBattleConsequence;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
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
   public static void updateDestruction(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level, long shipId, BlockPos destructionPos) {
      if (data.hired) {
         TaovTeamShipdockStorage shipdockStorage = TaovTeamShipdockStorage.get(level);
         TaovTeamShipdockData shipdockData = shipdockStorage.getOrCreate(data.team);
         List<AIVehicleUnit> toRemoveUnit = new ArrayList<>();
         List<AIVehicleUnit> toRecycle = new ArrayList<>();

         for (AIVehicleUnit vehicleUnit : shipdockData.deployed) {
            if (vehicleUnit.namespace.equals(data.namespace) && vehicleUnit.name.equals(data.name)) {
               if (data.hpRemain > 0.7) {
                  toRecycle.add(vehicleUnit);
               } else {
                  toRemoveUnit.add(vehicleUnit);
               }
               break;
            }
         }

         shipdockData.deployedShipId.remove(shipId);
         shipdockData.deployed.removeAll(toRemoveUnit);
         shipdockData.deployed.removeAll(toRecycle);
         shipdockData.reserved.addAll(toRecycle);
         shipdockStorage.m_77762_();
      } else {
         Map<String, Double> percentageContributions = percentageContribution(data);
         TaovTeamStatsUtils.updateTeamBattleStats(data, destruction, level, destructionPos);
         changeFriendliness(data, destruction, data.faction, level, percentageContributions, -0.04);
         if (data.isInFleet) {
            TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
            TaovFleetData fleet = fleetStorage.get(data.fleet);
            if (fleet != null) {
               fleet.mission.onShipDestroy(data, destruction, level, fleet);
               fleet.removeDeployedShip(data, shipId);
               if (fleet.deployedShips.isEmpty() && fleet.reservedShips.isEmpty() && fleet.mission.onMissionFail(level, fleet)) {
                  TaovFleetUtils.removeFleet(fleet.fleetId, level);
               }
            }
         }

         if (data.isInBattle) {
            TaovBattleStorage storage = TaovBattleStorage.get(level);
            TaovBattleData battle = storage.get(data.battle);
            if (battle == null) {
               return;
            }

            double deltaProgress = (double)data.strength / (double)battle.strength;
            if (destruction.equals(AIDestroyType.TIME_OUT)) {
               deltaProgress *= 1.0 - 1.5 * data.hpRemain;
            } else if (destruction.equals(AIDestroyType.OUT_OF_RANGE)) {
               deltaProgress *= 0.8 - 1.8 * data.hpRemain;
            }

            battle.progress += deltaProgress;
            AABB battleBox = getBattleAABB(battle);
            Component progressMessage = Component.m_237110_("message.taov_core.battle.progress", new Object[]{String.format("%.2f", battle.progress)});
            sendMessageToPlayersInAABB(level, progressMessage, battleBox);
            if (!data.contribution.isEmpty() && deltaProgress > 0.0) {
               if (battle.withTeam) {
                  battle.battleContributions.put(battle.team, (double)data.strength);
               } else {
                  for (Entry<String, Double> percentageContribution : percentageContributions.entrySet()) {
                     battle.battleContributions.put(percentageContribution.getKey(), percentageContribution.getValue() * (double)data.strength);
                  }
               }
            }

            if (checkBattleCompleted(battle)) {
               removeBattle(battle, level, storage);
            }

            storage.m_77762_();
         }
      }
   }

   public static void removeBattle(TaovBattleData battle, ServerLevel level, TaovBattleStorage storage) {
      onBattleComplete(battle, level);
      long battleKey = battle.pos.m_121878_();
      storage.remove(battleKey);
      TaovNetworks.syncBattleRemove(battleKey);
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
      if (battle.withFaction) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(battle.faction);
         if (faction == null) {
            return;
         }

         AABB battleBox = getBattleAABB(battle);
         if (progress > 0.25) {
            double totalContribution = battle.battleContributions.values().stream().mapToDouble(Double::doubleValue).sum();
            TaovTeamVaultStorage teamStorage = TaovTeamVaultStorage.get(level);

            for (Entry<String, Double> contribution : battle.battleContributions.entrySet()) {
               double percentage = contribution.getValue() / totalContribution;

               for (AbstractBattleConsequence winConsequence : battle.winConsequences) {
                  winConsequence.execute(battle, level, contribution.getKey(), faction, percentage, progress);
               }

               IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, contribution.getKey());
               relation.conflictPoints = relation.conflictPoints + (int)((double)battle.strength * progress * percentage);
               TaovMissionStorage missionStorage = TaovMissionStorage.get(level);
               TaovMissionData missionData = missionStorage.getOrCreate(contribution.getKey());
               TaovMissionUtils.updateMissionTask(missionData, battle, percentage, level);
               TaovAdvancements.WIN_BATTLE.award(level, contribution.getKey());
            }

            if (battle.withTeam) {
               TaovWorldStatsStorage.get(level).addNews(NewsEntry.playerWin(battle.team, faction, 0.15), 0.9, 0.1);
            }

            teamStorage.m_77762_();
         } else if (!(progress < -0.25)) {
            Component neutralMessage = Component.m_237110_(
               "message.taov_core.battle.neutral", new Object[]{TaovNameUtils.getFactionDisplayName(faction.name1, faction.name2)}
            );
            level.m_7654_().m_6846_().m_11314_().forEach(player -> player.m_213846_(neutralMessage));
         } else {
            double progressRev = -progress;
            if (battle.withTeam) {
               for (AbstractBattleConsequence loseConsequence : battle.loseConsequences) {
                  loseConsequence.execute(battle, level, battle.team, faction, 1.0, progressRev);
               }

               IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, battle.team);
               relation.conflictPoints = relation.conflictPoints + (int)((double)battle.strength * progress);
               TaovAdvancements.LOSE_BATTLE.award(level, battle.team);
               TaovWorldStatsStorage.get(level).addNews(NewsEntry.chiefdomWin(battle.team, faction, 0.1), 0.9, 0.1);
            }
         }

         IslandPlayerRelationData relationData = TaovIslandUtils.getFactionPlayerRelation(faction, battle.team);
         relationData.conflictPoints = relationData.conflictPoints + (int)((double)battle.strength * progress);
         TaovIslandStatsStorage.get(level).m_77762_();
         factionStorage.m_77762_();
         removeShipsInBattle(battle);
         grantPlayerProtectionAfterBattle(battle, level);
      }
   }

   public static AABB getBattleAABB(TaovBattleData battleData) {
      BlockPos center = battleData.pos;
      int range = battleData.range;
      return new AABB(
         (double)(center.m_123341_() - range),
         0.0,
         (double)(center.m_123343_() - range),
         (double)(center.m_123341_() + range),
         300.0,
         (double)(center.m_123343_() + range)
      );
   }

   public static void removeShipsInBattle(TaovBattleData battleData) {
      Optional<ServerShip> ships = AIServer.MANAGER.getShipIntersecting(getBattleAABB(battleData));
      if (!ships.isEmpty()) {
         for (long shipId : ships.stream().map(Ship::getId).toList()) {
            if (AIServer.MANAGER.isAI(shipId)) {
               AIBlockNetwork network = AIServer.MANAGER.getNetworkOf(shipId);
               AIVehicleBlackboard data = network != null ? network.getAttachedData().get(TaovAISpawningUtils.AI_INFO) : null;
               if (data != null && data.isInBattle) {
                  AIServer.MANAGER.discard(shipId);
               }
            }
         }
      }
   }

   public static void grantPlayerProtectionAfterBattle(TaovBattleData battleData, ServerLevel level) {
      for (ServerPlayer player : level.m_45976_(ServerPlayer.class, getBattleAABB(battleData))) {
         player.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SHIP_PROTECTION_EFFECT.get(), 18000, 0, false, false));
      }
   }

   public static void changeFriendliness(
      AIVehicleBlackboard data, AIDestroyType destruction, long factionKey, ServerLevel level, Map<String, Double> percentage, double deltaFriendliness
   ) {
      if (data.hasBelonging) {
         if (destruction.equals(AIDestroyType.NO_MASS) || !(data.hpRemain > 0.25)) {
            changeFriendliness(factionKey, level, percentage, deltaFriendliness, data.isFriendly);
         }
      }
   }

   public static void changeFriendliness(long factionKey, ServerLevel level, Map<String, Double> percentage, double deltaFriendliness, boolean isFriendly) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         for (Entry<String, Double> entry : percentage.entrySet()) {
            IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, entry.getKey());
            relation.friendliness = relation.friendliness + deltaFriendliness * entry.getValue();
            if (isFriendly) {
               relation.friendliness += deltaFriendliness * 0.5;
            }

            relation.limitFriendliness();
         }

         factionStorage.m_77762_();
      }
   }

   public static void mergeLoots(ServerLevel level, String pool, Map<String, Double> percentage, int totalCount) {
      TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(level);

      for (Entry<String, Double> entry : percentage.entrySet()) {
         TaovTeamVaultData teamData = vaultStorage.getOrCreate(entry.getKey());
         teamData.loots.merge(pool, (int)(entry.getValue() * (double)totalCount), Integer::sum);
      }

      vaultStorage.m_77762_();
   }

   public static Map<String, Double> percentageContribution(AIVehicleBlackboard data) {
      Map<String, Double> percentageContribution = new HashMap<>();
      if (!data.contribution.isEmpty()) {
         double sumMass = data.contribution.values().stream().mapToDouble(Double::doubleValue).sum() + 1.0;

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

   public static void removeFactionBattleWithTeam(TaovFactionData faction, String teamKey, ServerLevel level) {
      TaovBattleStorage battleStorage = TaovBattleStorage.get(level);
      List<TaovBattleData> toRemove = new ArrayList<>();
      ObjectIterator var5 = battleStorage.getMap().long2ObjectEntrySet().iterator();

      while (var5.hasNext()) {
         Entry<Long, TaovBattleData> entry = (Entry<Long, TaovBattleData>)var5.next();
         TaovBattleData battle = entry.getValue();
         if (battle.withFaction && battle.faction == faction.factionId && battle.withTeam && battle.team.equals(teamKey)) {
            toRemove.add(entry.getValue());
         }
      }

      for (TaovBattleData battle : toRemove) {
         removeBattle(battle, level, battleStorage);
      }
   }
}
