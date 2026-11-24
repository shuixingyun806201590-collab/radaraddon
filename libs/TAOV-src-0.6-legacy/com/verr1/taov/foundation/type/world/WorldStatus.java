package com.verr1.taov.foundation.type.world;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.util.TaovLangUtils;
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
   BATTLESHIP_MOON(WorldStatus.StatusType.CHALLENGE_EVENT, 2, false, 1, 1.0, "battleship_moon") {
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
      }
   },
   HEADACHE(WorldStatus.StatusType.CHALLENGE_EVENT, 3, true, 1, 1.0, "headache") {
      @Override
      public void executeEvent(ServerLevel level) {
      }
   },
   WILD_HUNT(WorldStatus.StatusType.CHALLENGE_EVENT, 3, true, 2, 1.0, "wild_hunt") {
      @Override
      public void executeEvent(ServerLevel level) {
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
