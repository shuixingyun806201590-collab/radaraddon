package com.verr1.taov.workers;

import com.verr1.taov.Config;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamHistoricalStatisticsStorage;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTeamStatsUtils;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

public class WorldEventRefresher {
   public static final TicketType<Long> SHIP_GENERATOR_TICKET = TicketType.m_9462_("taov_core:trade_refresher", Long::compareTo);
   private static final Map<ResourceKey<Level>, WorldEventRefresher> managers = new ConcurrentHashMap<>();
   public final ServerLevel serverLevel;
   public static final int tradeRefreshPeriod = (Integer)Config.TRADE_REFRESH_PERIOD.get();
   public static int tradeRefreshCounter = 0;
   public static final int worldEventRefreshPeriod = (Integer)Config.WORLD_EVENT_REFRESH_PERIOD.get();
   public static int worldEventRefreshCounter = 0;
   public static double randomEventChance = (Double)Config.RANDOM_EVENT_CHANCE.get();
   public static int statisticsRefreshPeriod = (Integer)Config.STATISTICS_REFRESH_PERIOD.get();

   public static WorldEventRefresher getManagerForLevel(ServerLevel level) {
      return managers.computeIfAbsent(level.m_46472_(), k -> new WorldEventRefresher(level));
   }

   public static void onServerTick(ServerTickEvent event) {
      if (event.phase == Phase.END) {
         ServerLevel level = event.getServer().m_129880_(Level.f_46428_);
         if (level == null) {
            return;
         }

         long time = level.m_46468_();
         if (time % 24000L == 1145L) {
            TaovWorldStatsStorage storage = TaovWorldStatsStorage.get(level);
            TaovWorldStatsData data = storage.getOrCreate(0L);
            if (data == null) {
               return;
            }

            int days = data.days++;
            onDaysChanged(event, days, level);
            storage.m_77762_();
         }
      }
   }

   public static void onDaysChanged(ServerTickEvent event, int day, ServerLevel level) {
      if (day != 0) {
         refreshTeam(level);
         if (day % statisticsRefreshPeriod == 0) {
            refreshStats(level);
         }

         if (worldEventRefreshCounter > 0) {
            worldEventRefreshCounter--;
         }

         if (worldEventRefreshCounter == 0) {
            TaovWorldStatsStorage storage = TaovWorldStatsStorage.get(level);
            TaovWorldStatsData data = storage.getOrCreate(0L);
            WorldStatus newEvent;
            String translateKey;
            if (data.currentWorldStatus.getStatusType().equals(WorldStatus.StatusType.POSITIVE_EVENT)) {
               newEvent = TaovMathUtils.selectWorldEventByWeight(WorldStatus.getWorldStatusByType(WorldStatus.StatusType.HARMFUL_EVENT));
               translateKey = "display.taov_core.title." + newEvent.getEventKey();
            } else {
               newEvent = WorldStatus.NOTHING_HAPPENS;
               translateKey = "display.taov_core.title.common";
            }

            data.currentWorldStatus = newEvent;

            for (ServerPlayer sp : level.m_7654_().m_6846_().m_11314_()) {
               sp.m_213846_(Component.m_237115_(translateKey));
            }
         }

         if (day % worldEventRefreshPeriod == 0 && Math.random() < randomEventChance) {
            worldEventRefreshCounter = refreshEvents(level);
         }

         staticVacantShips(level);
      }
   }

   public static int refreshEvents(ServerLevel level) {
      TaovWorldStatsStorage storage = TaovWorldStatsStorage.get(level);
      TaovWorldStatsData data = storage.getOrCreate(0L);
      List<WorldStatus> eventCandidates;
      if (data.currentWorldStatus.getStatusType().equals(WorldStatus.StatusType.POSITIVE_EVENT)) {
         eventCandidates = WorldStatus.getWorldStatusByType(WorldStatus.StatusType.HARMFUL_EVENT);
      } else {
         eventCandidates = WorldStatus.getNaturalWorldStatus();
      }

      WorldStatus nextEvent = TaovMathUtils.selectWorldEventByWeight(eventCandidates);
      data.currentWorldStatus = data.nextWorldStatus;
      data.nextWorldStatus = nextEvent;
      WorldStatus triggeredEvent = data.nextWorldStatus;
      triggeredEvent.executeEvent(level);
      data.worldPeriodicalProperties.updateValues();
      TaovMod.LOGGER.info("Updated next events as" + data.currentWorldStatus.getEventKey());
      String translateKey = "display.taov_core.title." + data.currentWorldStatus.getEventKey();

      for (ServerPlayer sp : level.m_7654_().m_6846_().m_11314_()) {
         sp.m_213846_(Component.m_237115_(translateKey));
         Holder<SoundEvent> holder = BuiltInRegistries.f_256894_.m_263177_(data.currentWorldStatus.getSoundEvent());
         sp.f_8906_
            .m_9829_(
               new ClientboundSoundPacket(
                  holder, SoundSource.PLAYERS, sp.m_20185_(), sp.m_20186_(), sp.m_20189_(), 0.8F, 1.0F, RandomSource.m_216327_().m_188505_()
               )
            );
      }

      return TaovMathUtils.randIntInclusive(1, 2);
   }

   public static void staticVacantShips(ServerLevel level) {
      if ((Boolean)Config.STATIC_EVERYDAY.get()) {
         TaovTeamShipsStorage shipsStorage = TaovTeamShipsStorage.get(level);
         AIServer.MANAGER.getAllShips().forEach(ship -> {
            if (!AIServer.MANAGER.isAI(ship.getId())) {
               TaovTeamShipsData shipData = shipsStorage.get(ship.getId());
               if (shipData == null) {
                  ship.setStatic(true);
               }
            }
         });
         level.m_7654_().m_6846_().m_11314_().forEach(player -> player.m_213846_(Component.m_237115_("event.taov_core.set_static")));
      }
   }

   public static void refreshStats(ServerLevel serverLevel) {
      TaovTeamStatisticsStorage statistics = TaovTeamStatisticsStorage.get(serverLevel);
      TaovTeamHistoricalStatisticsStorage historical = TaovTeamHistoricalStatisticsStorage.get(serverLevel);
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(serverLevel);
      Map<String, TaovTeamStatisticsData> periodicStats = statistics.getMap();

      for (Entry<String, TaovTeamStatisticsData> periodic : periodicStats.entrySet()) {
         TaovTeamStatsUtils.updateAndSyncHistoricalStats(historical, periodic.getValue(), periodic.getKey());
         TaovTeamStatsUtils.updateHistoricalStats(serverLevel, periodic.getValue(), periodic.getKey());
      }

      ObjectIterator var7 = playerStorage.getMap().values().iterator();

      while (var7.hasNext()) {
         TaovPlayerStatsData playerData = (TaovPlayerStatsData)var7.next();
         playerData.challengePeriod = false;
      }

      playerStorage.m_77762_();
      historical.m_77762_();
      statistics.clearAll();
   }

   public static void refreshTeam(ServerLevel serverLevel) {
      TaovPlayerStatsStorage teamStorage = TaovPlayerStatsStorage.get(serverLevel);
      TaovTeamVaultStorage teamVaultStorage = TaovTeamVaultStorage.get(serverLevel);
      ObjectIterator var3 = teamStorage.getMap().entrySet().iterator();

      while (var3.hasNext()) {
         Entry<String, TaovPlayerStatsData> entry = (Entry<String, TaovPlayerStatsData>)var3.next();
         TaovPlayerStatsData playerData = entry.getValue();
         if (playerData.reputation > 1.0) {
            playerData.relationSupport = playerData.relationSupport + (int)((playerData.reputation - 1.0) * 100.0);
            playerData.reputation -= 0.01;
            if (playerData.relationSupport > 1200) {
               playerData.relationSupport = 1200;
            }
         }

         if (playerData.noPirates && playerData.isMetropolitan) {
            TaovTeamVaultData vaultData = teamVaultStorage.getOrCreate(entry.getKey());
            if (vaultData.vault < 0) {
               playerData.noPirates = false;
            } else {
               vaultData.vault = vaultData.vault - playerData.playerLevel * 18;
            }
         }
      }

      teamStorage.m_77762_();
      teamVaultStorage.m_77762_();
   }

   public WorldEventRefresher(ServerLevel level) {
      this.serverLevel = level;
   }

   public void onWorldUnload() {
   }
}
