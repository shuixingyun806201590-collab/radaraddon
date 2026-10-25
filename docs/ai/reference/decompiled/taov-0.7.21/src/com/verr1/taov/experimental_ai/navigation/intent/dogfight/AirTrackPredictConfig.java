package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

public record AirTrackPredictConfig(
   int minimumSamples,
   int maximumSamples,
   double minimumTurnAngleRad,
   double minimumAngularSpeedRadPerSecond,
   double residualRatioTolerance,
   double confidenceThreshold,
   double horizonSeconds
) {
   public AirTrackPredictConfig(
      int minimumSamples,
      int maximumSamples,
      double minimumTurnAngleRad,
      double minimumAngularSpeedRadPerSecond,
      double residualRatioTolerance,
      double confidenceThreshold,
      double horizonSeconds
   ) {
      minimumSamples = Math.max(3, minimumSamples);
      maximumSamples = Math.max(minimumSamples, maximumSamples);
      minimumTurnAngleRad = Math.max(0.0, minimumTurnAngleRad);
      minimumAngularSpeedRadPerSecond = Math.max(0.0, minimumAngularSpeedRadPerSecond);
      residualRatioTolerance = Math.max(0.001, residualRatioTolerance);
      confidenceThreshold = Math.max(0.0, Math.min(1.0, confidenceThreshold));
      horizonSeconds = Math.max(0.1, horizonSeconds);
      this.minimumSamples = minimumSamples;
      this.maximumSamples = maximumSamples;
      this.minimumTurnAngleRad = minimumTurnAngleRad;
      this.minimumAngularSpeedRadPerSecond = minimumAngularSpeedRadPerSecond;
      this.residualRatioTolerance = residualRatioTolerance;
      this.confidenceThreshold = confidenceThreshold;
      this.horizonSeconds = horizonSeconds;
   }

   public static AirTrackPredictConfig defaults() {
      return new AirTrackPredictConfig(5, 10, Math.toRadians(12.0), Math.toRadians(8.0), 0.75, 0.2, 2.5);
   }
}
