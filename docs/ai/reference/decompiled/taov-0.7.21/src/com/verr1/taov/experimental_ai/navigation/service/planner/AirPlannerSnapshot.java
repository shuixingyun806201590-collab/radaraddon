package com.verr1.taov.experimental_ai.navigation.service.planner;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerResult;
import org.jetbrains.annotations.NotNull;

public record AirPlannerSnapshot(
   AirPlannerPhase phase,
   String desiredKey,
   String activeKey,
   AirPlannerResult result,
   boolean submittedThisTick,
   long lastSubmittedTick,
   long lastAcceptedTick,
   String reason
) {
   public AirPlannerSnapshot(
      AirPlannerPhase phase,
      String desiredKey,
      String activeKey,
      AirPlannerResult result,
      boolean submittedThisTick,
      long lastSubmittedTick,
      long lastAcceptedTick,
      String reason
   ) {
      phase = phase == null ? AirPlannerPhase.IDLE : phase;
      desiredKey = desiredKey == null ? "" : desiredKey;
      activeKey = activeKey == null ? "" : activeKey;
      result = result == null ? AirPlannerResult.empty() : result;
      reason = reason == null ? "unknown" : reason;
      this.phase = phase;
      this.desiredKey = desiredKey;
      this.activeKey = activeKey;
      this.result = result;
      this.submittedThisTick = submittedThisTick;
      this.lastSubmittedTick = lastSubmittedTick;
      this.lastAcceptedTick = lastAcceptedTick;
      this.reason = reason;
   }

   public static AirPlannerSnapshot idle(String reason) {
      return new AirPlannerSnapshot(
         AirPlannerPhase.IDLE, "", "", AirPlannerResult.empty(), false, Long.MIN_VALUE, Long.MIN_VALUE, reason == null ? "idle" : reason
      );
   }

   public boolean hasUsablePlan() {
      return this.result.isUsable();
   }

   public boolean activeMatches(@NotNull String requestKey) {
      return !requestKey.isBlank() && requestKey.equals(this.activeKey);
   }
}
