package com.verr1.taov.util;

import com.mojang.authlib.GameProfile;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.index.TaovAdvancements;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
            TaovAdvancements.FORM_TEAM.award(member);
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
               TaovAdvancements.FORM_TEAM.award(player);
               syncDataFromPlayer(player, team);
               return teamIndex;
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
         scoreboard.m_6519_(player.m_6302_(), team);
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
      teamData.reputation = Math.min(teamData.reputation, playerData.reputation);
      teamData.playerLevel = Math.max(teamData.playerLevel, playerData.playerLevel);
      teamData.experience = 0.0;
      dataStorage.put(player.m_20148_().toString(), newData);
   }

   public static void syncDataFromPlayer(ServerPlayer player, PlayerTeam team) {
      ServerLevel level = player.m_284548_();
      TaovPlayerStatsStorage dataStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = dataStorage.getOrCreate(player.m_20148_().toString());
      TaovPlayerStatsData teamData = dataStorage.getOrCreate(team.m_5758_());
      teamData.reputation = Math.min(teamData.reputation, playerData.reputation);
      teamData.playerLevel = Math.max(teamData.playerLevel, playerData.playerLevel);
      dataStorage.m_77762_();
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

   public static boolean hasPlayerOnline(MinecraftServer server, String teamKey) {
      Scoreboard sb = server.m_129896_();
      PlayerTeam team = sb.m_83489_(teamKey);
      if (team == null) {
         UUID uuid;
         try {
            uuid = UUID.fromString(teamKey);
         } catch (IllegalArgumentException var6) {
            return false;
         }

         return server.m_6846_().m_11259_(uuid) != null;
      } else {
         for (String entry : team.m_6809_()) {
            if (server.m_6846_().m_11255_(entry) != null) {
               return true;
            }
         }

         return false;
      }
   }

   public static Optional<ServerPlayer> getPlayerByName(String playerName, ServerLevel level) {
      ServerPlayer player = level.m_7654_().m_6846_().m_11255_(playerName);
      return player == null ? Optional.empty() : Optional.of(player);
   }

   public static Optional<ServerPlayer> getPlayerByUUID(String playerName, ServerLevel level) {
      UUID uuid;
      try {
         uuid = UUID.fromString(playerName);
      } catch (IllegalArgumentException var4) {
         return Optional.empty();
      }

      ServerPlayer player = level.m_7654_().m_6846_().m_11259_(uuid);
      return player == null ? Optional.empty() : Optional.of(player);
   }

   public static void leaveTeamInPage(ServerPlayer player, int amount) {
      if (TaovTradeUtils.consumeEmeraldsInPack(player, amount)) {
         player.m_213846_(Component.m_237115_("message.taov_core.team.leave.success"));
         leaveTeam(player);
      } else {
         player.m_213846_(Component.m_237115_("message.taov_core.team.leave.fail"));
      }
   }

   public static void switchPirateReduction(ServerPlayer player, ServerLevel level) {
      String playerKey = getPlayerDataKey(player);
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerKey);
      if (playerData.isMetropolitan) {
         if (playerData.noPirates) {
            playerData.noPirates = false;
         } else {
            if (!TaovTradeUtils.consumeEmeraldsInPack(player, 100)) {
               return;
            }

            playerData.noPirates = true;
         }

         playerStorage.m_77762_();
      }
   }

   public static boolean isPlayerInAnyTeam(String inputKey, ServerLevel level) {
      Scoreboard sb = level.m_6188_();
      if (sb.m_83489_(inputKey) != null) {
         return false;
      } else {
         for (PlayerTeam team : sb.m_83491_()) {
            for (String memberName : team.m_6809_()) {
               Optional<GameProfile> profile = level.m_7654_().m_129927_().m_10996_(memberName);
               if (profile.isPresent() && profile.get().getId().toString().equals(inputKey)) {
                  return true;
               }
            }
         }

         return false;
      }
   }
}
