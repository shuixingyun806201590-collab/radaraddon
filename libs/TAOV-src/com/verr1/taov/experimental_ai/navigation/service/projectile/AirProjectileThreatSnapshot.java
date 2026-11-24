package com.verr1.taov.experimental_ai.navigation.service.projectile;

public record AirProjectileThreatSnapshot(
   String desiredKey, String activeKey, AirProjectileThreatResult result, boolean analyzedThisTick, long lastAnalyzedTick, String reason
) {
   public AirProjectileThreatSnapshot(
      String desiredKey, String activeKey, AirProjectileThreatResult result, boolean analyzedThisTick, long lastAnalyzedTick, String reason
   ) {
      desiredKey = desiredKey == null ? "" : desiredKey;
      activeKey = activeKey == null ? "" : activeKey;
      result = result == null ? AirProjectileThreatResult.empty("missing_result") : result;
      reason = reason == null ? "unknown" : reason;
      this.desiredKey = desiredKey;
      this.activeKey = activeKey;
      this.result = result;
      this.analyzedThisTick = analyzedThisTick;
      this.lastAnalyzedTick = lastAnalyzedTick;
      this.reason = reason;
   }

   public static AirProjectileThreatSnapshot idle(String reason) {
      return new AirProjectileThreatSnapshot("", "", AirProjectileThreatResult.empty(reason), false, Long.MIN_VALUE, reason == null ? "idle" : reason);
   }
}
