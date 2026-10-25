package com.verr1.taov.experimental_ai.navigation.intent.api;

public record AirExecutionProfile(AirFinalAvoidanceHint finalAvoidance) {
   private static final AirExecutionProfile BASELINE = new AirExecutionProfile(AirFinalAvoidanceHint.baseline());

   public AirExecutionProfile(AirFinalAvoidanceHint finalAvoidance) {
      finalAvoidance = finalAvoidance == null ? AirFinalAvoidanceHint.baseline() : finalAvoidance;
      this.finalAvoidance = finalAvoidance;
   }

   public static AirExecutionProfile baseline() {
      return BASELINE;
   }

   public static AirExecutionProfile of(AirFinalAvoidanceHint finalAvoidance) {
      return new AirExecutionProfile(finalAvoidance);
   }
}
