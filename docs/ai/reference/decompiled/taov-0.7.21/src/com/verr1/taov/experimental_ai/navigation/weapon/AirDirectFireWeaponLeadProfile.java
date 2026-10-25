package com.verr1.taov.experimental_ai.navigation.weapon;

public record AirDirectFireWeaponLeadProfile(double fallbackLeadTime, double aimExtrapolateTime, double releaseAxisTolerance, double releaseLateralTolerance) {
   public AirDirectFireWeaponLeadProfile(double fallbackLeadTime, double aimExtrapolateTime, double releaseAxisTolerance, double releaseLateralTolerance) {
      fallbackLeadTime = Math.max(0.0, fallbackLeadTime);
      aimExtrapolateTime = Math.max(0.0, aimExtrapolateTime);
      releaseAxisTolerance = Math.max(0.0, releaseAxisTolerance);
      releaseLateralTolerance = Math.max(0.0, releaseLateralTolerance);
      this.fallbackLeadTime = fallbackLeadTime;
      this.aimExtrapolateTime = aimExtrapolateTime;
      this.releaseAxisTolerance = releaseAxisTolerance;
      this.releaseLateralTolerance = releaseLateralTolerance;
   }
}
