package com.verr1.taov.experimental_naval.weapon.aim;

public record NavalCoarseAimConfig(
   int sampleCount,
   double minTime,
   double minTimeScale,
   double maxTimeScale,
   double extraTime,
   double maxTime,
   double rootTolerance,
   double approximateSpeedTolerance,
   double refineGradient,
   int refineIterations
) {
   public NavalCoarseAimConfig(
      int sampleCount,
      double minTime,
      double minTimeScale,
      double maxTimeScale,
      double extraTime,
      double maxTime,
      double rootTolerance,
      double approximateSpeedTolerance,
      double refineGradient,
      int refineIterations
   ) {
      sampleCount = Math.max(4, sampleCount);
      minTime = Math.max(0.01, minTime);
      minTimeScale = Math.max(0.05, minTimeScale);
      maxTimeScale = Math.max(minTimeScale + 0.05, maxTimeScale);
      extraTime = Math.max(0.0, extraTime);
      maxTime = Math.max(minTime, maxTime);
      rootTolerance = Math.max(1.0E-8, rootTolerance);
      approximateSpeedTolerance = Math.max(0.0, approximateSpeedTolerance);
      refineGradient = Math.max(1.0E-5, refineGradient);
      refineIterations = Math.max(1, refineIterations);
      this.sampleCount = sampleCount;
      this.minTime = minTime;
      this.minTimeScale = minTimeScale;
      this.maxTimeScale = maxTimeScale;
      this.extraTime = extraTime;
      this.maxTime = maxTime;
      this.rootTolerance = rootTolerance;
      this.approximateSpeedTolerance = approximateSpeedTolerance;
      this.refineGradient = refineGradient;
      this.refineIterations = refineIterations;
   }

   public static NavalCoarseAimConfig standard() {
      return new NavalCoarseAimConfig(18, 0.05, 0.25, 4.0, 1.5, 20.0, 0.001, 3.0, 0.05, 8);
   }
}
