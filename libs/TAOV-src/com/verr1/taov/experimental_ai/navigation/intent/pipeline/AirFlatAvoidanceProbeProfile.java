package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class AirFlatAvoidanceProbeProfile {
   @AIParam(
      key = "probeDistance",
      description = "Forward straight-line obstacle query distance in blocks.",
      min = 8.0
   )
   private double probeDistance = 80.0;
   @AIParam(
      key = "longitudinalStep",
      description = "Distance between consecutive obstacle sweeps along the forward path.",
      min = 1.0
   )
   private double longitudinalStep = 5.0;
   @AIParam(
      key = "corridorHalfWidth",
      description = "Half-width of the straight obstacle query corridor.",
      min = 0.0
   )
   private double corridorHalfWidth = 20.0;
   @AIParam(
      key = "lateralStep",
      description = "Spacing between left/right sweep lanes inside the obstacle query corridor.",
      min = 1.0
   )
   private double lateralStep = 5.0;
   @AIParam(
      key = "collisionInflate",
      description = "Extra collision inflation used when sweeping the straight avoidance corridor.",
      min = 0.0
   )
   private int collisionInflate = 2;
   @AIParam(
      key = "maxRecordedObstacles",
      description = "Maximum number of obstacle samples retained for steering decisions.",
      min = 1.0
   )
   private int maxRecordedObstacles = 8;
   @AIParam(
      key = "fanHalfAngleRad",
      description = "Half-angle of the horizontal avoidance fan used to estimate nearby open lanes.",
      min = 0.0,
      max = 3.15
   )
   private double fanHalfAngleRad = Math.PI / 3;
   @AIParam(
      key = "fanRayCount",
      description = "How many horizontal fan candidates are sampled when estimating local corridor openness.",
      min = 1.0
   )
   private int fanRayCount = 5;
   @AIParam(
      key = "fanReuseForwardTolerance",
      description = "How far the aircraft may move forward/backward relative to the previous fan origin while still reusing the fan scan.",
      min = 0.0
   )
   private double fanReuseForwardTolerance = 6.0;
   @AIParam(
      key = "fanReuseLateralTolerance",
      description = "How far the aircraft may drift laterally relative to the previous fan origin while still reusing the fan scan.",
      min = 0.0
   )
   private double fanReuseLateralTolerance = 4.0;
   @AIParam(
      key = "fanReuseHeadingToleranceRad",
      description = "How much the aircraft heading may change while still reusing the horizontal fan scan.",
      min = 0.0,
      max = 3.15
   )
   private double fanReuseHeadingToleranceRad = 0.18;
   @AIParam(
      key = "reuseLateralTolerance",
      description = "How far the new straight obstacle query may drift laterally while still reusing the previous coverage.",
      min = 0.0
   )
   private double reuseLateralTolerance = 8.0;
   @AIParam(
      key = "reuseLongitudinalTolerance",
      description = "How far the new straight obstacle query may advance along the previous spine while still reusing the previous coverage.",
      min = 0.0
   )
   private double reuseLongitudinalTolerance = 40.0;
   @AIParam(
      key = "reuseHeadingToleranceRad",
      description = "How much the straight obstacle query yaw may change while still reusing previous coverage.",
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

   public int collisionInflate() {
      return this.collisionInflate;
   }

   public int maxRecordedObstacles() {
      return this.maxRecordedObstacles;
   }

   public double fanHalfAngleRad() {
      return this.fanHalfAngleRad;
   }

   public int fanRayCount() {
      return this.fanRayCount;
   }

   public double fanReuseForwardTolerance() {
      return this.fanReuseForwardTolerance;
   }

   public double fanReuseLateralTolerance() {
      return this.fanReuseLateralTolerance;
   }

   public double fanReuseHeadingToleranceRad() {
      return this.fanReuseHeadingToleranceRad;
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
