package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import org.jetbrains.annotations.NotNull;

public record AirAvoidanceQuerySnapshot(
   String desiredKey,
   String activeKey,
   AirAvoidanceQueryResult result,
   AirAvoidanceQueryTrace debugTrace,
   AirAvoidanceReuseDecision reuseDecision,
   boolean queriedThisTick,
   long lastQueriedTick,
   String reason
) {
   public AirAvoidanceQuerySnapshot(
      String desiredKey,
      String activeKey,
      AirAvoidanceQueryResult result,
      AirAvoidanceQueryTrace debugTrace,
      AirAvoidanceReuseDecision reuseDecision,
      boolean queriedThisTick,
      long lastQueriedTick,
      String reason
   ) {
      desiredKey = desiredKey == null ? "" : desiredKey;
      activeKey = activeKey == null ? "" : activeKey;
      result = result == null ? AirAvoidanceQueryResult.empty("missing_result") : result;
      debugTrace = debugTrace == null ? AirAvoidanceQueryTrace.empty() : debugTrace;
      reuseDecision = reuseDecision == null ? AirAvoidanceReuseDecision.NO_REUSE : reuseDecision;
      reason = reason == null ? "unknown" : reason;
      this.desiredKey = desiredKey;
      this.activeKey = activeKey;
      this.result = result;
      this.debugTrace = debugTrace;
      this.reuseDecision = reuseDecision;
      this.queriedThisTick = queriedThisTick;
      this.lastQueriedTick = lastQueriedTick;
      this.reason = reason;
   }

   public static AirAvoidanceQuerySnapshot idle(String reason) {
      return new AirAvoidanceQuerySnapshot(
         "",
         "",
         AirAvoidanceQueryResult.empty(reason),
         AirAvoidanceQueryTrace.empty(),
         AirAvoidanceReuseDecision.NO_REUSE,
         false,
         Long.MIN_VALUE,
         reason == null ? "idle" : reason
      );
   }

   public boolean hasResult() {
      return this.result.hasCoverage();
   }

   public boolean activeMatches(@NotNull String requestKey) {
      return !requestKey.isBlank() && requestKey.equals(this.activeKey);
   }
}
