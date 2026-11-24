package com.verr1.taov.experimental_ai.navigation.weapon;

public record AirLinearWeaponLeadProfile(
   double predictHitTime,
   double releaseDistanceTolerance,
   double releaseLateralTolerance,
   double binaryTolerance,
   double numericTolerance,
   double numericGradientStep,
   int binaryMaxIterations,
   int numericMaxIterations
) {
   public AirLinearWeaponLeadProfile(
      double predictHitTime,
      double releaseDistanceTolerance,
      double releaseLateralTolerance,
      double binaryTolerance,
      double numericTolerance,
      double numericGradientStep,
      int binaryMaxIterations,
      int numericMaxIterations
   ) {
      predictHitTime = Math.max(0.0, predictHitTime);
      releaseDistanceTolerance = Math.max(0.0, releaseDistanceTolerance);
      releaseLateralTolerance = Math.max(0.0, releaseLateralTolerance);
      binaryTolerance = Math.max(1.0E-8, binaryTolerance);
      numericTolerance = Math.max(1.0E-8, numericTolerance);
      numericGradientStep = Math.max(1.0E-6, numericGradientStep);
      binaryMaxIterations = Math.max(1, binaryMaxIterations);
      numericMaxIterations = Math.max(1, numericMaxIterations);
      this.predictHitTime = predictHitTime;
      this.releaseDistanceTolerance = releaseDistanceTolerance;
      this.releaseLateralTolerance = releaseLateralTolerance;
      this.binaryTolerance = binaryTolerance;
      this.numericTolerance = numericTolerance;
      this.numericGradientStep = numericGradientStep;
      this.binaryMaxIterations = binaryMaxIterations;
      this.numericMaxIterations = numericMaxIterations;
   }
}
