package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class AirFlatTerrainProbeProfile {
   @AIParam(
      key = "probeDistance",
      description = "Forward straight-line terrain probe distance in blocks.",
      min = 8.0
   )
   private double probeDistance = 60.0;
   @AIParam(
      key = "longitudinalStep",
      description = "Distance between terrain samples along the forward path.",
      min = 1.0
   )
   private double longitudinalStep = 5.0;
   @AIParam(
      key = "corridorHalfWidth",
      description = "Half-width of the sampled terrain corridor around the straight path.",
      min = 0.0
   )
   private double corridorHalfWidth = 12.0;
   @AIParam(
      key = "lateralStep",
      description = "Distance between lateral terrain samples inside the corridor.",
      min = 1.0
   )
   private double lateralStep = 6.0;
   @AIParam(
      key = "reuseLateralTolerance",
      description = "How far the new straight path may drift laterally while still reusing the previous terrain sampling.",
      min = 0.0
   )
   private double reuseLateralTolerance = 10.0;
   @AIParam(
      key = "reuseLongitudinalTolerance",
      description = "How far the new straight path may advance along the previous spine while still reusing the previous terrain sampling.",
      min = 0.0
   )
   private double reuseLongitudinalTolerance = 30.0;
   @AIParam(
      key = "reuseHeadingToleranceRad",
      description = "How much the straight path yaw may change while still reusing the previous terrain sampling.",
      min = 0.0,
      max = 3.15
   )
   private double reuseHeadingToleranceRad = 0.35;

   public double probeDistance() {
      return this.probeDistance;
   }

   public double longitudinalStep() {
      return this.longitudinalStep;
   }

   public double corridorHalfWidth() {
      return this.corridorHalfWidth;
   }

   public double lateralStep() {
      return this.lateralStep;
   }

   public double reuseLateralTolerance() {
      return this.reuseLateralTolerance;
   }

   public double reuseLongitudinalTolerance() {
      return this.reuseLongitudinalTolerance;
   }

   public double reuseHeadingToleranceRad() {
      return this.reuseHeadingToleranceRad;
   }
}
