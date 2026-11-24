package com.verr1.taov.experimental_ai.navigation.weapon;

public record AirBallisticWeaponLeadProfile(
   double fallbackLeadTime, double preciseSolveMaxDistance, double farReferenceAheadDistance, double releaseAxisTolerance, double releaseLateralTolerance
) {
   public AirBallisticWeaponLeadProfile(
      double fallbackLeadTime, double preciseSolveMaxDistance, double farReferenceAheadDistance, double releaseAxisTolerance, double releaseLateralTolerance
   ) {
      fallbackLeadTime = Math.max(0.0, fallbackLeadTime);
      preciseSolveMaxDistance = Math.max(0.0, preciseSolveMaxDistance);
      farReferenceAheadDistance = Math.max(0.0, farReferenceAheadDistance);
      releaseAxisTolerance = Math.max(0.0, releaseAxisTolerance);
      releaseLateralTolerance = Math.max(0.0, releaseLateralTolerance);
      this.fallbackLeadTime = fallbackLeadTime;
      this.preciseSolveMaxDistance = preciseSolveMaxDistance;
      this.farReferenceAheadDistance = farReferenceAheadDistance;
      this.releaseAxisTolerance = releaseAxisTolerance;
      this.releaseLateralTolerance = releaseLateralTolerance;
   }
}
