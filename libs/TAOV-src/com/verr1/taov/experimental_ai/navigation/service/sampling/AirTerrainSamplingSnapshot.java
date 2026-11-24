package com.verr1.taov.experimental_ai.navigation.service.sampling;

import org.jetbrains.annotations.NotNull;

public record AirTerrainSamplingSnapshot(
   String desiredKey,
   String activeKey,
   AirTerrainSampleResult result,
   AirTerrainSamplingTrace debugTrace,
   AirTerrainReuseDecision reuseDecision,
   boolean sampledThisTick,
   long lastSampledTick,
   String reason
) {
   public AirTerrainSamplingSnapshot(
      String desiredKey,
      String activeKey,
      AirTerrainSampleResult result,
      AirTerrainSamplingTrace debugTrace,
      AirTerrainReuseDecision reuseDecision,
      boolean sampledThisTick,
      long lastSampledTick,
      String reason
   ) {
      desiredKey = desiredKey == null ? "" : desiredKey;
      activeKey = activeKey == null ? "" : activeKey;
      result = result == null ? AirTerrainSampleResult.empty("missing_result") : result;
      debugTrace = debugTrace == null ? AirTerrainSamplingTrace.empty() : debugTrace;
      reuseDecision = reuseDecision == null ? AirTerrainReuseDecision.NO_REUSE : reuseDecision;
      reason = reason == null ? "unknown" : reason;
      this.desiredKey = desiredKey;
      this.activeKey = activeKey;
      this.result = result;
      this.debugTrace = debugTrace;
      this.reuseDecision = reuseDecision;
      this.sampledThisTick = sampledThisTick;
      this.lastSampledTick = lastSampledTick;
      this.reason = reason;
   }

   public static AirTerrainSamplingSnapshot idle(String reason) {
      return new AirTerrainSamplingSnapshot(
         "",
         "",
         AirTerrainSampleResult.empty(reason),
         AirTerrainSamplingTrace.empty(),
         AirTerrainReuseDecision.NO_REUSE,
         false,
         Long.MIN_VALUE,
         reason == null ? "idle" : reason
      );
   }

   public boolean hasResult() {
      return this.result.hasPeak();
   }

   public boolean activeMatches(@NotNull String requestKey) {
      return !requestKey.isBlank() && requestKey.equals(this.activeKey);
   }
}
