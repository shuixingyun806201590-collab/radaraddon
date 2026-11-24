package com.verr1.taov.util;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;

public class TaovTeamUtils {
   public static final List<ChatFormatting> TEAM_COLORS = List.of(
      ChatFormatting.BLACK,
      ChatFormatting.DARK_BLUE,
      ChatFormatting.DARK_GREEN,
      ChatFormatting.DARK_AQUA,
      ChatFormatting.DARK_RED,
      ChatFormatting.DARK_PURPLE,
      ChatFormatting.GOLD,
      ChatFormatting.GRAY,
      ChatFormatting.DARK_GRAY,
      ChatFormatting.BLUE,
      ChatFormatting.GREEN,
      ChatFormatting.AQUA,
      ChatFormatting.RED,
      ChatFormatting.LIGHT_PURPLE,
      ChatFormatting.YELLOW,
      ChatFormatting.WHITE
   );
   public static final int MAX_LEVEL = 5;

   public static Team getOrCreateTeam(ServerPlayer player) {
      Team team = player.m_5647_();
      if (team == null) {
         Scoreboard scoreboard = player.m_36329_();
         PlayerTeam newTeam = scoreboard.m_83500_(player.m_7755_().getString() + "_team");
         if (newTeam == null) {
            newTeam = scoreboard.m_83492_(player.m_7755_().getString() + "_team");
         }

         scoreboard.m_6546_(player.m_6302_(), newTeam);
         team = newTeam;
      }

      return team;
   }

   public static boolean joinTeam(ServerPlayer member, ServerPlayer host) {
      PlayerTeam team = (PlayerTeam)host.m_5647_();
      if (team == null) {
         return false;
      } else {
         PlayerTeam memberTeam = (PlayerTeam)member.m_5647_();
         if (memberTeam != null && memberTeam == team) {
            return false;
         } else {
            Scoreboard scoreboard = host.m_36329_();
            scoreboard.m_6546_(member.m_6302_(), team);
            syncDataFromPlayer(member, team);
            return true;
         }
      }
   }

   public static String getPlayerDataKey(ServerPlayer player) {
      Team team = player.m_5647_();
      return team == null ? player.m_20148_().toString() : team.m_5758_();
   }

   public static String createTeam(ServerPlayer player) {
      PlayerTeam team = (PlayerTeam)player.m_5647_();
      if (team != null) {
         return "fail";
      } else {
         Scoreboard scoreboard = player.m_36329_();

         String teamIndex;
         for (teamIndex = Integer.toString(TaovMathUtils.randIntInclusive(0, 9));
            team == null;
            teamIndex = teamIndex + Integer.toString(TaovMathUtils.randIntInclusive(0, 9))
         ) {
            if (scoreboard.m_83489_(teamIndex) == null) {
               team = scoreboard.m_83492_(teamIndex);
               scoreboard.m_6546_(player.m_6302_(), team);
               syncDataFromPlayer(player, team);
            }
         }

         return teamIndex;
      }
   }

   public static boolean deleteTeamIfEmpty(Scoreboard scoreboard, PlayerTeam team, ServerPlayer player) {
      if (team.m_6809_().isEmpty()) {
         scoreboard.m_83475_(team);
         ServerLevel level = player.m_284548_();
         TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
         dataStorage.remove(team.m_5758_());
         return true;
      } else {
         return false;
      }
   }

   public static boolean leaveTeam(ServerPlayer player) {
      PlayerTeam team = (PlayerTeam)player.m_5647_();
      if (team == null) {
         return false;
      } else {
         Scoreboard scoreboard = player.m_36329_();
         scoreboard.m_83475_(team);
         syncDataFromTeam(player, team);
         deleteTeamIfEmpty(scoreboard, team, player);
         return true;
      }
   }

   public static void syncDataFromTeam(ServerPlayer player, PlayerTeam team) {
      ServerLevel level = player.m_284548_();
      TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = dataStorage.getOrCreate(player.m_20148_().toString());
      TaovPlayerStatsData teamData = dataStorage.getOrCreate(team.m_5758_());
      TaovPlayerStatsData newData = TaovPlayerStatsData.getDefault();
      newData.reputation = Math.min(teamData.reputation, playerData.reputation);
      newData.playerLevel = Math.max(teamData.playerLevel, playerData.playerLevel);
      newData.experience = 0.0;
      dataStorage.put(player.m_20148_().toString(), newData);
   }

   public static void syncDataFromPlayer(ServerPlayer player, PlayerTeam team) {
      ServerLevel level = player.m_284548_();
      TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = dataStorage.getOrCreate(player.m_20148_().toString());
      TaovPlayerStatsData teamData = dataStorage.getOrCreate(team.m_5758_());
      TaovPlayerStatsData newData = TaovPlayerStatsData.getDefault();
      newData.reputation = Math.min(teamData.reputation, playerData.reputation);
      newData.playerLevel = Math.max(teamData.playerLevel, playerData.playerLevel);
      newData.experience = teamData.experience;
      dataStorage.put(team.m_5758_(), newData);
   }

   public static boolean setPlayerTeamLevel(ServerPlayer player, ServerLevel level, int teamLevel) {
      if (player == null) {
         return false;
      } else {
         String key = getPlayerDataKey(player);
         TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
         dataStorage.changeLevel(teamLevel, key);
         dataStorage.m_77762_();
         return true;
      }
   }

   public static boolean setPlayerTeamReputation(ServerPlayer player, ServerLevel level, double reputation) {
      if (player == null) {
         return false;
      } else {
         String key = getPlayerDataKey(player);
         TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
         dataStorage.changeReputation(key, reputation);
         dataStorage.m_77762_();
         return true;
      }
   }

   public static boolean forceAddLevel(ServerPlayer player, ServerLevel level) {
      if (player == null) {
         return false;
      } else {
         String key = getPlayerDataKey(player);
         TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData oldData = dataStorage.getOrCreate(key);
         int oldLevel = oldData.playerLevel;
         if (oldLevel < 5) {
            dataStorage.changeLevel(++oldLevel, key);
            dataStorage.m_77762_();
            return true;
         } else {
            return false;
         }
      }
   }

   public static boolean forceRemoveLevel(ServerPlayer player, ServerLevel level) {
      if (player == null) {
         return false;
      } else {
         String key = getPlayerDataKey(player);
         TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData oldData = dataStorage.getOrCreate(key);
         int oldLevel = oldData.playerLevel;
         if (oldLevel > 0) {
            dataStorage.changeLevel(--oldLevel, key);
            dataStorage.m_77762_();
            return true;
         } else {
            return false;
         }
      }
   }

   public static void addExpForUpgrade(ServerPlayer player, ServerLevel level, double exp) {
      if (player != null) {
         String key = getPlayerDataKey(player);
         addExpForUpgrade(key, level, exp);
      }
   }

   public static void addExpForUpgrade(String key, ServerLevel level, double exp) {
      TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData oldData = dataStorage.getOrCreate(key);
      int currentLevel = oldData.playerLevel;
      if (currentLevel < 5) {
         double expRequired = getExpForNextLevel(currentLevel);
         double addedExp = oldData.experience + exp;
         if (addedExp >= expRequired) {
            dataStorage.upgradeLevel(key);
         } else {
            dataStorage.addExp(key, exp);
         }

         dataStorage.m_77762_();
      }
   }

   public static double getExpForNextLevel(int currentLevel) {
      return (double)(35 * currentLevel * currentLevel * currentLevel + 150 * currentLevel * currentLevel + 270 * currentLevel + 3);
   }

   public static List<ServerPlayer> getOnlinePlayersInTeam(MinecraftServer server, String teamName) {
      Scoreboard sb = server.m_129896_();
      PlayerTeam team = sb.m_83489_(teamName);
      if (team == null) {
         return List.of();
      } else {
         List<ServerPlayer> result = new ArrayList<>();

         for (String entry : team.m_6809_()) {
            ServerPlayer sp = server.m_6846_().m_11255_(entry);
            if (sp != null) {
               result.add(sp);
            }
         }

         return result;
      }
   }
}
