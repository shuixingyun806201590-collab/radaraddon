package com.verr1.taov.experimental_ai.navigation.intent.pursuit;

import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.weapon.AirDirectFireWeaponLeadProfile;

public final class FlatBallisticPursuitIntentConfig extends FlatPursuitIntentConfig {
   @AIParam(
      key = "pursuitHeightOffset",
      description = "Low-altitude chase height used while ballistic pursuit is active.",
      min = 0.0
   )
   private double pursuitHeightOffset = 20.0;
   @AIParam(
      key = "fallbackLeadTime",
      description = "Fallback lead time used by cannon/autocannon pursuit when direct-fire solving is unavailable.",
      min = 0.0
   )
   private double fallbackLeadTime = 1.5;
   @AIParam(
      key = "aimExtrapolateTime",
      description = "Short target extrapolation horizon used to seed the direct-fire pursuit aim solver.",
      min = 0.0
   )
   private double aimExtrapolateTime = 0.35;
   @AIParam(
      key = "releaseAxisTolerance",
      description = "Cannon/autocannon pursuit along-axis miss tolerance for release requests.",
      min = 0.0
   )
   private double releaseAxisTolerance = 35.0;
   @AIParam(
      key = "releaseLateralTolerance",
      description = "Cannon/autocannon pursuit lateral miss tolerance for release requests.",
      min = 0.0
   )
   private double releaseLateralTolerance = 20.0;

   @Override
   public double pursuitHeightOffset() {
      return this.pursuitHeightOffset;
   }

   @Override
   public double referenceDistanceLeadTime() {
      return this.fallbackLeadTime;
   }

   public AirDirectFireWeaponLeadProfile directFireLeadProfile() {
      return new AirDirectFireWeaponLeadProfile(this.fallbackLeadTime, this.aimExtrapolateTime, this.releaseAxisTolerance, this.releaseLateralTolerance);
   }
}
