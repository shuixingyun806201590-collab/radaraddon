package com.verr1.taov.foundation.type.world;

import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.taov.util.TaovLangUtils;

public enum GenericWorldDifficulty {
   COMMON(1, 1.0, 1.0, "common"),
   MILD(1, 0.7, 0.8, "mild"),
   RESTLESS(1, 1.3, 1.4, "restless");

   private final int weight;
   private final double enemyMultiplier;
   private final double tradeMultiplier;
   private final String key;

   private GenericWorldDifficulty(int weight, double enemyMultiplier, double tradeMultiplier, String key) {
      this.weight = weight;
      this.enemyMultiplier = enemyMultiplier;
      this.tradeMultiplier = tradeMultiplier;
      this.key = key;
   }

   public int getStatusWeight() {
      return this.weight;
   }

   public double getEnemyMultiplier() {
      return this.enemyMultiplier;
   }

   public double getTradeMultiplier() {
      return this.tradeMultiplier;
   }

   public String getWorldDifficultyKey() {
      return this.key;
   }

   public static void register() {
      TaovLangUtils.registerDefaultDescription(WorldStatus.class, ComponentUtils.literals(new String[]{"Some Convenience"}));
   }
}
