package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;

public final class DogfightTargetingScoreMemory {
   private String rememberedAttackKey = "";
   private long rememberedAttackTick = Long.MIN_VALUE;
   private String rememberedThreatKey = "";
   private long rememberedThreatTick = Long.MIN_VALUE;

   public void observeAttack(AirTargetCandidate currentSelection, long gameTick) {
      if (currentSelection != null && currentSelection.key() != null && !currentSelection.key().isBlank()) {
         this.rememberedAttackKey = currentSelection.key();
         this.rememberedAttackTick = gameTick;
      }
   }

   public void observeThreat(AirTargetCandidate currentThreat, long gameTick) {
      if (currentThreat != null && currentThreat.key() != null && !currentThreat.key().isBlank()) {
         this.rememberedThreatKey = currentThreat.key();
         this.rememberedThreatTick = gameTick;
      }
   }

   public double attackMemoryBonus(String candidateKey, long gameTick, double weight, int memoryTicks) {
      return this.memoryBonus(candidateKey, gameTick, weight, memoryTicks, this.rememberedAttackKey, this.rememberedAttackTick);
   }

   public double threatMemoryBonus(String candidateKey, long gameTick, double weight, int memoryTicks) {
      return this.memoryBonus(candidateKey, gameTick, weight, memoryTicks, this.rememberedThreatKey, this.rememberedThreatTick);
   }

   public String rememberedAttackKey() {
      return this.rememberedAttackKey;
   }

   public String rememberedThreatKey() {
      return this.rememberedThreatKey;
   }

   private double memoryBonus(String candidateKey, long gameTick, double weight, int memoryTicks, String rememberedKey, long rememberedTick) {
      if (candidateKey == null || candidateKey.isBlank() || rememberedKey == null || rememberedKey.isBlank()) {
         return 0.0;
      } else if (candidateKey.equals(rememberedKey) && !(weight <= 0.0) && memoryTicks > 0 && rememberedTick != Long.MIN_VALUE) {
         long age = Math.max(0L, gameTick - rememberedTick);
         if (age >= (long)memoryTicks) {
            return 0.0;
         } else {
            double factor = 1.0 - (double)age / (double)memoryTicks;
            return Math.max(0.0, weight * factor);
         }
      } else {
         return 0.0;
      }
   }
}
