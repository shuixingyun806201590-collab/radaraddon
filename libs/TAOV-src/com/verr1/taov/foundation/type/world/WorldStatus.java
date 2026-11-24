package com.verr1.taov.foundation.type.world;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.util.TaovLangUtils;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;

public enum WorldStatus {
   NOTHING_HAPPENS(WorldStatus.StatusType.COMMON, 20, false, 1, 1.0, "common") {
      @Override
      public void executeEvent(ServerLevel level) {
      }
   },
   BATTLESHIP_MOON(WorldStatus.StatusType.CHALLENGE_EVENT, 2, true, 1, 1.0, "battleship_moon") {
      @Override
      public void executeEvent(ServerLevel level) {
      }
   },
   RIOT(WorldStatus.StatusType.HARMFUL_EVENT, 1, false, 3, 1.0, "riot") {
      @Override
      public void executeEvent(ServerLevel level) {
      }
   },
   EMERALD_RUSH(WorldStatus.StatusType.CHALLENGE_EVENT, 2, true, 1, 1.0, "emerald_rush") {
      @Override
      public void executeEvent(ServerLevel level) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         ObjectIterator var3 = factionStorage.getMap().values().iterator();

         while (var3.hasNext()) {
            TaovFactionData faction = (TaovFactionData)var3.next();
            FactionProperties properties = faction.factionProperties;
            if (properties.economyLevel < 5.0) {
               properties.economyLevel = Math.min(5.0, properties.economyLevel + 0.1 + Math.random() * 0.3);
            }
         }

         factionStorage.m_77762_();
      }
   },
   HEADACHE(WorldStatus.StatusType.CHALLENGE_EVENT, 3, true, 1, 1.0, "headache") {
      @Override
      public void executeEvent(ServerLevel level) {
      }
   },
   WILD_HUNT(WorldStatus.StatusType.CHALLENGE_EVENT, 2, true, 2, 1.0, "wild_hunt") {
      @Override
      public void executeEvent(ServerLevel level) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         ObjectIterator worldStorage = factionStorage.getMap().values().iterator();

         while (worldStorage.hasNext()) {
            TaovFactionData faction = (TaovFactionData)worldStorage.next();
            FactionProperties properties = faction.factionProperties;
            if (properties.militaryLevel > 3.5) {
               properties.militaryLevel = Math.max(1.0, properties.militaryLevel - Math.random() * 0.6);
            }

            if (properties.techLevel > 3.5) {
               properties.techLevel = Math.max(1.0, properties.techLevel - Math.random() * 0.3);
            }

            if (properties.industryLevel > 3.5) {
               properties.industryLevel = Math.max(1.0, properties.industryLevel - Math.random() * 0.4);
            }
         }

         TaovWorldStatsStorage worldStoragex = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStoragex.getOrCreate(0L);
         worldData.worldPeriodicalProperties.tradeProsperity = worldData.worldPeriodicalProperties.tradeProsperity - Math.random() * 0.1;
         worldData.worldPeriodicalProperties.limitAll();
         worldStoragex.m_77762_();
         factionStorage.m_77762_();
      }
   },
   TECH_FEVER(WorldStatus.StatusType.CHALLENGE_EVENT, 3, true, 1, 1.0, "tech_fever") {
      @Override
      public void executeEvent(ServerLevel level) {
      }
   },
   DEAD_WISPER(WorldStatus.StatusType.CHALLENGE_EVENT, 3, true, 1, 1.0, "dead_wisper") {
      @Override
      public void executeEvent(ServerLevel level) {
      }

      @Override
      public SoundEvent getSoundEvent() {
         return TaovSoundEvents.DEAD_WISPER.getMainEvent();
      }
   },
   TORPEDO_UNSOLD(WorldStatus.StatusType.CHALLENGE_EVENT, 3, true, 2, 1.0, "torpedo_unsold") {
      @Override
      public void executeEvent(ServerLevel level) {
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         worldData.worldPeriodicalProperties.tradeProsperity = worldData.worldPeriodicalProperties.tradeProsperity + Math.random() * 0.08 + 0.02;
         worldData.worldPeriodicalProperties.limitAll();
         worldStorage.m_77762_();
      }
   };

   private final WorldStatus.StatusType statusType;
   private final int weight;
   private final boolean natural;
   private final int maximumAIAround;
   private final double tradeMultiplier;
   private final String key;

   private WorldStatus(WorldStatus.StatusType statusType, int weight, boolean natural, int maximumAIAround, double tradeMultiplier, String key) {
      this.statusType = statusType;
      this.weight = weight;
      this.natural = natural;
      this.maximumAIAround = maximumAIAround;
      this.tradeMultiplier = tradeMultiplier;
      this.key = key;
   }

   public abstract void executeEvent(ServerLevel var1);

   public SoundEvent getSoundEvent() {
      return TaovSoundEvents.COMMON_EVENT.getMainEvent();
   }

   public WorldStatus.StatusType getStatusType() {
      return this.statusType;
   }

   public int getStatusWeight() {
      return this.weight;
   }

   public boolean isNatural() {
      return this.natural;
   }

   public int getMaximumAIAround() {
      return this.maximumAIAround;
   }

   public double getTradeMultiplier() {
      return this.tradeMultiplier;
   }

   public String getEventKey() {
      return this.key;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(WorldStatus.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }

   public static List<WorldStatus> getRandomPoolStatus() {
      return List.of(BATTLESHIP_MOON, RIOT);
   }

   public static List<WorldStatus> getWorldStatusByType(WorldStatus.StatusType statusType) {
      List<WorldStatus> out = new ArrayList<>();

      for (WorldStatus ws : values()) {
         if (ws.getStatusType().equals(statusType)) {
            out.add(ws);
         }
      }

      return out;
   }

   public static List<WorldStatus> getNaturalWorldStatus() {
      List<WorldStatus> out = new ArrayList<>();

      for (WorldStatus ws : values()) {
         if (ws.isNatural()) {
            out.add(ws);
         }
      }

      return out;
   }

   public static enum StatusType {
      COMMON,
      POSITIVE_EVENT,
      HARMFUL_EVENT,
      CHALLENGE_EVENT,
      SPECIAL_EVENT;
   }
}
