package com.verr1.taov.experimental_ai.navigation.service.passability;

public record AirPassabilityQuerySnapshot(
   String desiredKey, String activeKey, AirPassabilityQueryResult result, boolean queriedThisTick, long lastQueriedTick, String reason
) {
   public AirPassabilityQuerySnapshot(
      String desiredKey, String activeKey, AirPassabilityQueryResult result, boolean queriedThisTick, long lastQueriedTick, String reason
   ) {
      desiredKey = desiredKey == null ? "" : desiredKey;
      activeKey = activeKey == null ? "" : activeKey;
      result = result == null ? AirPassabilityQueryResult.empty("missing_result") : result;
      reason = reason == null ? "unknown" : reason;
      this.desiredKey = desiredKey;
      this.activeKey = activeKey;
      this.result = result;
      this.queriedThisTick = queriedThisTick;
      this.lastQueriedTick = lastQueriedTick;
      this.reason = reason;
   }

   public static AirPassabilityQuerySnapshot idle(String reason) {
      return new AirPassabilityQuerySnapshot("", "", AirPassabilityQueryResult.empty(reason), false, Long.MIN_VALUE, reason == null ? "idle" : reason);
   }
}
