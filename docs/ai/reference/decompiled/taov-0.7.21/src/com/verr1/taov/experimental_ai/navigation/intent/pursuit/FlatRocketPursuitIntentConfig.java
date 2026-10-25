package com.verr1.taov.experimental_ai.navigation.intent.pursuit;

import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.weapon.AirBallisticWeaponLeadProfile;

public final class FlatRocketPursuitIntentConfig extends FlatPursuitIntentConfig {
   @AIParam(
      key = "pursuitHeightOffset",
      description = "Low-altitude chase height used while rocket pursuit is active.",
      min = 0.0,
      importance = 1
   )
   private double pursuitHeightOffset = 24.0;
   @AIParam(
      key = "targetSpeedBias",
      description = "Maximum extra chase speed that rocket pursuit may add on top of the target speed while recovering the firing line.",
      min = 0.0
   )
   private double targetSpeedBias = 24.0;
   @AIParam(
      key = "speedProjectionDistance",
      description = "Projected intercept-distance band used by rocket pursuit to ramp speed corrections. Lower values react more aggressively.",
      min = 1.0
   )
   private double speedProjectionDistance = 48.0;
   @AIParam(
      key = "fallbackLeadTime",
      description = "Fallback rocket lead time used when precise rocket pursuit solving is unavailable.",
      min = 0.0
   )
   private double fallbackLeadTime = 2.5;
   @AIParam(
      key = "preciseSolveMaxDistance",
      description = "Maximum target distance that still uses the precise rocket pursuit impact solver.",
      min = 0.0
   )
   private double preciseSolveMaxDistance = 500.0;
   @AIParam(
      key = "farReferenceAheadDistance",
      description = "Forward coarse reference distance used by rocket pursuit when the target is too far for precise impact solving.",
      min = 0.0
   )
   private double farReferenceAheadDistance = 24.0;
   @AIParam(
      key = "releaseAxisTolerance",
      description = "Rocket pursuit along-axis miss tolerance for release requests.",
      min = 0.0
   )
   private double releaseAxisTolerance = 18.0;
   @AIParam(
      key = "releaseLateralTolerance",
      description = "Rocket pursuit lateral miss tolerance for release requests.",
      min = 0.0
   )
   private double releaseLateralTolerance = 12.0;

   @Override
   public double pursuitHeightOffset() {
      return this.pursuitHeightOffset;
   }

   @Override
   public double targetSpeedBias() {
      return this.targetSpeedBias;
   }

   @Override
   public double speedProjectionDistance() {
      return this.speedProjectionDistance;
   }

   @Override
   public double referenceDistanceLeadTime() {
      return this.fallbackLeadTime;
   }

   public AirBallisticWeaponLeadProfile rocketLeadProfile() {
      return new AirBallisticWeaponLeadProfile(
         this.fallbackLeadTime, this.preciseSolveMaxDistance, this.farReferenceAheadDistance, this.releaseAxisTolerance, this.releaseLateralTolerance
      );
   }
}
