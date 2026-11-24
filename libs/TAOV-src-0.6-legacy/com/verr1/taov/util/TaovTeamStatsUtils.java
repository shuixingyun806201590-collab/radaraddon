package com.verr1.taov.util;

import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsStorage;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.index.TaovStats;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

public class TaovTeamStatsUtils {
   public static void updateTeamBattleStats(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level) {
      TaovTeamStatisticsStorage teamStorage = TaovTeamStatisticsStorage.get(level);
      TaovMissionStorage missionStorage = TaovMissionStorage.get(level);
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
               teamData.destroyedShips++;
               teamData.destroyShipStrength += strength;

               for (TaovMissionUnit mission : missionStorage.getOrCreate(maxKey).missions) {
                  boolean handled = false;

                  for (AbstractMissionTask taskx : mission.tasks) {
                     if (taskx.addProgress(data, destruction)) {
                        handled = true;
                        break;
                     }
                  }

                  if (handled) {
                     break;
                  }
               }
            }
         }
      } else if (data.type.equals("taov_core:aircraft") && destruction.equals(AIDestroyType.NO_MASS)) {
         String maxKey = percentageContribution.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(null);
         if (maxKey != null) {
            teamStorage.getOrCreate(maxKey).destroyedAircrafts++;
         }
      }

      teamStorage.m_77762_();
      missionStorage.m_77762_();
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
}
