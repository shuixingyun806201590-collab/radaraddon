package com.verr1.taov.experimental_ai.navigation.service.waiting;

public record AirClimbSafeSpec(double desiredSpeed, double climbBlend, boolean horizontalOnlyBase) implements AirWaitingManeuverSpec {
   public AirClimbSafeSpec(double desiredSpeed, double climbBlend, boolean horizontalOnlyBase) {
      desiredSpeed = Math.max(0.0, desiredSpeed);
      climbBlend = clamp01(climbBlend);
      this.desiredSpeed = desiredSpeed;
      this.climbBlend = climbBlend;
      this.horizontalOnlyBase = horizontalOnlyBase;
   }

   @Override
   public String typeId() {
      return "climb_safe";
   }

   private static double clamp01(double value) {
      return Math.max(0.0, Math.min(1.0, value));
   }
}
