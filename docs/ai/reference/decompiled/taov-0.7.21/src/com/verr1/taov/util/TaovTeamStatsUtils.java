package com.verr1.taov.util;

import com.verr1.taov.advancements.ShipDestroyedTrigger;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsStorage;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.index.TaovStats;
import com.verr1.taov.items.economy_daily.NewsEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

public class TaovTeamStatsUtils {
   public static void updateTeamBattleStats(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level, BlockPos destructPos) {
      TaovTeamStatisticsStorage teamStorage = TaovTeamStatisticsStorage.get(level);
      TaovMissionStorage missionStorage = TaovMissionStorage.get(level);
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
      Map<String, Double> percentageContribution = TaovBattleUtils.percentageContribution(data);
      if (data.type.equals("taov_core:ship")) {
         double totalDamagePortion = Math.min(1.0 - data.hpRemain, 1.0);
         int strength = data.strength;

         for (Entry<String, Double> entry : percentageContribution.entrySet()) {
            int damage = (int)(totalDamagePortion * entry.getValue() * (double)strength);
            TaovTeamStatisticsData teamData = teamStorage.getOrCreate(entry.getKey());
            teamData.strengthShipDamage += damage;
            TaovMissionData missionData = missionStorage.getOrCreate(entry.getKey());

            for (TaovMissionUnit mission : missionData.missions) {
               boolean handled = false;

               for (AbstractMissionTask task : mission.tasks) {
                  if (task.addProgress(damage)) {
                     handled = true;
                     break;
                  }
               }

               if (handled) {
                  break;
               }
            }
         }

         if (destruction.equals(AIDestroyType.NO_MASS)) {
            String maxKey = percentageContribution.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(null);
            if (maxKey != null) {
               TaovTeamStatisticsData teamData = teamStorage.getOrCreate(maxKey);
               TaovPlayerStatsData playerData = playerStorage.getOrCreate(maxKey);
               TaovAdvancements.DESTROY_SHIP.award(level, maxKey);
               ShipDestroyedTrigger.INSTANCE.trigger(level, maxKey, data);
               teamData.destroyedShips++;
               teamData.destroyShipStrength += strength;
               if (playerData.reputation < 1.0) {
                  playerData.reputation += 0.012;
                  playerData.relationSupport = playerData.relationSupport + (int)((double)data.strength * 0.05);
               }

               for (TaovMissionUnit mission : missionStorage.getOrCreate(maxKey).missions) {
                  boolean handled = false;

                  for (AbstractMissionTask taskx : mission.tasks) {
                     if (taskx.addProgress(data, destruction, destructPos)) {
                        handled = true;
                        break;
                     }
                  }

                  if (handled) {
                     break;
                  }
               }

               addDestroyedStat(level, maxKey, (ResourceLocation)TaovStats.DESTROY_SHIP.get());
               if (!data.isInFleet && !data.isInBattle && data.strength <= 180) {
                  TaovWorldStatsStorage.get(level).addNews(NewsEntry.shipDestroy(maxKey, data, 0.4), 0.16, 0.25);
               }

               if (data.strength > 180) {
                  TaovWorldStatsStorage.get(level).addNews(NewsEntry.shipDestroy(maxKey, data, 0.2), 1.0, 0.0);
               }
            }
         }
      } else if (data.type.equals("taov_core:aircraft") && destruction.equals(AIDestroyType.NO_MASS)) {
         String maxKey = percentageContribution.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(null);
         if (maxKey != null) {
            teamStorage.getOrCreate(maxKey).destroyedAircrafts++;
            addDestroyedStat(level, maxKey, (ResourceLocation)TaovStats.DESTROY_AIRCRAFT.get());
         }
      }

      teamStorage.m_77762_();
      missionStorage.m_77762_();
      playerStorage.m_77762_();
   }

   public static void updateAndSyncHistoricalStats(TaovTeamHistoricalStatisticsStorage historicalStorage, TaovTeamStatisticsData periodic, String key) {
      TaovTeamHistoricalStatisticsData historicalData = historicalStorage.getOrCreate(key);
      historicalData.totalDestroyedShips = historicalData.totalDestroyedShips + periodic.destroyedShips;
      historicalData.totalDestroyedAircrafts = historicalData.totalDestroyedAircrafts + periodic.destroyedAircrafts;
      historicalData.totalDestroyShipStrength = historicalData.totalDestroyShipStrength + periodic.destroyShipStrength;
      historicalData.totalStrengthShipDamage = historicalData.totalStrengthShipDamage + periodic.strengthShipDamage;
      if (periodic.destroyedShips > historicalData.maxPeriodicDestroyedShips) {
         historicalData.maxPeriodicDestroyedShips = periodic.destroyedShips;
         historicalData.maxPeriodicDestroyShipStrength = periodic.destroyShipStrength;
      }

      if (periodic.strengthShipDamage > historicalData.maxPeriodicStrengthShipDamage) {
         historicalData.maxPeriodicStrengthShipDamage = periodic.strengthShipDamage;
      }

      if (periodic.destroyedAircrafts > historicalData.maxPeriodicDestroyedAircrafts) {
         historicalData.maxPeriodicDestroyedAircrafts = periodic.destroyedAircrafts;
      }
   }

   public static void updateHistoricalStats(ServerLevel sLevel, TaovTeamStatisticsData periodic, String key) {
      Scoreboard scoreboard = sLevel.m_6188_();
      PlayerTeam playerTeam = scoreboard.m_83489_(key);
      if (playerTeam != null) {
         for (ServerPlayer player : getOnlinePlayers(playerTeam, sLevel)) {
            ServerStatsCounter stats = player.m_8951_();
            int maxPeriodical = stats.m_13015_(Stats.f_12988_.m_12902_((ResourceLocation)TaovStats.MAX_PERIODICAL_DAMAGE.get()));
            if (periodic.strengthShipDamage > maxPeriodical) {
               stats.m_6085_(player, Stats.f_12988_.m_12902_((ResourceLocation)TaovStats.MAX_PERIODICAL_DAMAGE.get()), periodic.strengthShipDamage);
            }
         }
      }
   }

   public static List<ServerPlayer> getOnlinePlayers(PlayerTeam team, ServerLevel level) {
      List<ServerPlayer> result = new ArrayList<>();
      MinecraftServer server = level.m_7654_();
      if (team != null && server != null) {
         for (String name : team.m_6809_()) {
            ServerPlayer sp = server.m_6846_().m_11255_(name);
            if (sp != null) {
               result.add(sp);
            }
         }

         return result;
      } else {
         return result;
      }
   }

   public static void addDestroyedStat(ServerLevel sLevel, String team, ResourceLocation statSource) {
      Scoreboard scoreboard = sLevel.m_6188_();
      PlayerTeam playerTeam = scoreboard.m_83489_(team);
      if (playerTeam == null) {
         try {
            MinecraftServer server = sLevel.m_7654_();
            ServerPlayer sp = server.m_6846_().m_11259_(UUID.fromString(team));
            if (sp != null) {
               addStatCount(sp, statSource, 1);
            }
         } catch (Exception var8) {
         }
      } else {
         for (ServerPlayer player : getOnlinePlayers(playerTeam, sLevel)) {
            addStatCount(player, statSource, 1);
         }
      }
   }

   public static void addStatCount(ServerPlayer player, ResourceLocation statSource, int change) {
      ServerStatsCounter stats = player.m_8951_();
      int raw = stats.m_13015_(Stats.f_12988_.m_12902_(statSource));
      stats.m_6085_(player, Stats.f_12988_.m_12902_(statSource), raw + change);
   }

   public static void changeReputation(Map<String, Double> portion, ServerLevel sLevel, double change) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(sLevel);

      for (Entry<String, Double> entry : portion.entrySet()) {
         TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(entry.getKey());
         if (playerData.reputation > 0.5) {
            playerData.reputation = playerData.reputation + change * entry.getValue();
         }
      }

      playerStatsStorage.m_77762_();
   }

   public static void changeReputationAboutFaction(Map<String, Double> portion, ServerLevel sLevel, double change) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(sLevel);

      for (Entry<String, Double> entry : portion.entrySet()) {
         TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(entry.getKey());
         double coef = 1.0;
         if (!playerData.isMetropolitan) {
            coef = 0.25;
         }

         if (playerData.reputation > 0.5 && playerData.reputation < 1.5) {
            playerData.reputation = playerData.reputation + change * entry.getValue() * coef;
         }
      }

      playerStatsStorage.m_77762_();
   }
}
