package com.verr1.taov.experimental_naval.weapon.feedback;

import org.jetbrains.annotations.NotNull;

public record NavalBatteryFeedback(
   NavalBatteryControlState state,
   String orderKey,
   String targetKey,
   int timeToReadyTicks,
   double solutionConfidence,
   double preferredBearingInShipRad,
   double bearingToleranceRad,
   double preferredRangeMin,
   double preferredRangeMax,
   boolean wantsHullAlignment,
   boolean holdingFire,
   String reason
) {
   private static final NavalBatteryFeedback IDLE = new NavalBatteryFeedback(
      NavalBatteryControlState.IDLE, "idle", "idle", 0, 0.0, 0.0, 0.0, 0.0, 0.0, false, false, "idle"
   );

   public NavalBatteryFeedback(
      NavalBatteryControlState state,
      String orderKey,
      String targetKey,
      int timeToReadyTicks,
      double solutionConfidence,
      double preferredBearingInShipRad,
      double bearingToleranceRad,
      double preferredRangeMin,
      double preferredRangeMax,
      boolean wantsHullAlignment,
      boolean holdingFire,
      String reason
   ) {
      state = state == null ? NavalBatteryControlState.IDLE : state;
      orderKey = orderKey != null && !orderKey.isBlank() ? orderKey : "none";
      targetKey = targetKey != null && !targetKey.isBlank() ? targetKey : "none";
      timeToReadyTicks = Math.max(0, timeToReadyTicks);
      solutionConfidence = Math.max(0.0, Math.min(1.0, solutionConfidence));
      bearingToleranceRad = Math.max(0.0, bearingToleranceRad);
      preferredRangeMin = Math.max(0.0, preferredRangeMin);
      preferredRangeMax = Math.max(preferredRangeMin, preferredRangeMax);
      holdingFire = holdingFire || state == NavalBatteryControlState.HOLDING_FIRE;
      reason = reason != null && !reason.isBlank() ? reason : state.name().toLowerCase();
      this.state = state;
      this.orderKey = orderKey;
      this.targetKey = targetKey;
      this.timeToReadyTicks = timeToReadyTicks;
      this.solutionConfidence = solutionConfidence;
      this.preferredBearingInShipRad = preferredBearingInShipRad;
      this.bearingToleranceRad = bearingToleranceRad;
      this.preferredRangeMin = preferredRangeMin;
      this.preferredRangeMax = preferredRangeMax;
      this.wantsHullAlignment = wantsHullAlignment;
      this.holdingFire = holdingFire;
      this.reason = reason;
   }

   @NotNull
   public static NavalBatteryFeedback idle() {
      return IDLE;
   }

   @NotNull
   public static NavalBatteryFeedback cleared(String reason) {
      return new NavalBatteryFeedback(NavalBatteryControlState.IDLE, "idle", "idle", 0, 0.0, 0.0, 0.0, 0.0, 0.0, false, false, reason);
   }

   public boolean isActionable() {
      return this.state == NavalBatteryControlState.TRACKING || this.state == NavalBatteryControlState.READY || this.state == NavalBatteryControlState.FIRING;
   }

   public boolean requiresHullAlignment() {
      return this.wantsHullAlignment && this.state != NavalBatteryControlState.DISABLED;
   }
}
