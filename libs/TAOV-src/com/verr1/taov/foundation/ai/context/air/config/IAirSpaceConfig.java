package com.verr1.taov.foundation.ai.context.air.config;

public interface IAirSpaceConfig {
   default double attackSafeHeight() {
      return 40.0;
   }

   default double escapeSafeHeight() {
      return 90.0;
   }

   default double attackAggressiveStart() {
      return 0.95;
   }

   default double attackPassiveStart() {
      return 0.55;
   }

   default double attackAggressivePivot() {
      return 1.0;
   }

   default double attackPassivePivot() {
      return 0.45;
   }

   default double escapeAggressiveStart() {
      return 0.95;
   }

   default double escapePassiveStart() {
      return 0.45;
   }

   default double escapeMaxAggressivePivot() {
      return 0.85;
   }

   default double escapeMinAggressivePivot() {
      return 0.35;
   }

   default double escapePassivePivot() {
      return 0.15;
   }

   default double evadeOmegaMin() {
      return 0.5;
   }

   default double evadeOmegaMax() {
      return 1.0;
   }

   default double evadeChangeChance() {
      return 0.5;
   }

   default double aimExtrapolate() {
      return 0.0;
   }
}
