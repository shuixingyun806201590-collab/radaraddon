package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

public interface FlatWeaponRunProfile {
   FlatCommonIntentConfig common();

   double desiredSpeed();

   default double guidanceLeadTime() {
      return 0.0;
   }

   default double heightOffset() {
      return this.approachHeightOffset();
   }

   double reenterHeightOffset();

   double approachHeightOffset();

   double phaseAltitudeTolerance();

   double reenterAlignDotThreshold();

   double turnDeadZoneRadiusScale();

   double turnDeadZoneRearDotThreshold();

   default double nominalAimConeHalfAngleRad() {
      return Math.toRadians(80.0);
   }

   default double terrainSamplingAimBlend() {
      return 0.55;
   }
}
