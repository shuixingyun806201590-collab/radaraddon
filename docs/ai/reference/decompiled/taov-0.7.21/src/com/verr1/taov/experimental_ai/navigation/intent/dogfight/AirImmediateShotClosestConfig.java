package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

public record AirImmediateShotClosestConfig(double minimumTimeSeconds, double maximumTimeSeconds, int sampleCount) {
   public AirImmediateShotClosestConfig(double minimumTimeSeconds, double maximumTimeSeconds, int sampleCount) {
      minimumTimeSeconds = Math.max(0.0, minimumTimeSeconds);
      maximumTimeSeconds = Math.max(minimumTimeSeconds + 0.001, maximumTimeSeconds);
      sampleCount = Math.max(3, sampleCount);
      this.minimumTimeSeconds = minimumTimeSeconds;
      this.maximumTimeSeconds = maximumTimeSeconds;
      this.sampleCount = sampleCount;
   }

   public static AirImmediateShotClosestConfig defaults() {
      return new AirImmediateShotClosestConfig(0.05, 2.5, 41);
   }
}
