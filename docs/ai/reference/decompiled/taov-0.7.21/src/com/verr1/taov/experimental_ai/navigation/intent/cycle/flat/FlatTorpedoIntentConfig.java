package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.weapon.AirLinearWeaponLeadProfile;

public final class FlatTorpedoIntentConfig implements FlatLinearWeaponRunProfile {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Cruise speed requested while flying the flat torpedo attack run.",
      min = 0.0
   )
   private double desiredSpeed = 64.0;
   @AIParam(
      key = "predictHitTime",
      description = "Preview time horizon used to build the flat torpedo lead point before solving the final release moment.",
      min = 0.0
   )
   private double predictHitTime = 10.0;
   @AIParam(
      key = "guidanceLeadTime",
      description = "Target lead time used to build the flat torpedo navigation reference point.",
      min = 0.0
   )
   private double guidanceLeadTime = 10.0;
   @AIParam(
      key = "releaseDistanceTolerance",
      description = "Maximum forward-axis range error between the aircraft's current firing lane and the solved torpedo intercept point before a release request is emitted.",
      min = 0.0
   )
   private double releaseDistanceTolerance = 20.0;
   @AIParam(
      key = "releaseLateralTolerance",
      description = "Maximum lateral offset from the aircraft's current forward firing lane that is still considered a valid torpedo release window.",
      min = 0.0
   )
   private double releaseLateralTolerance = 24.0;
   @AIParam(
      key = "binaryTolerance",
      description = "Tolerance used for the coarse bracket solve in the torpedo release-time solver.",
      min = 0.0
   )
   private double binaryTolerance = 0.001;
   @AIParam(
      key = "numericTolerance",
      description = "Tolerance used for the refinement solve in the torpedo release-time solver.",
      min = 0.0
   )
   private double numericTolerance = 0.001;
   @AIParam(
      key = "numericGradientStep",
      description = "Gradient step used during torpedo release-time refinement.",
      min = 0.0
   )
   private double numericGradientStep = 0.1;
   @AIParam(
      key = "binaryMaxIterations",
      description = "Maximum iterations for the coarse bracket solve in the torpedo release-time solver.",
      min = 1.0
   )
   private int binaryMaxIterations = 20;
   @AIParam(
      key = "numericMaxIterations",
      description = "Maximum iterations for the refinement solve in the torpedo release-time solver.",
      min = 1.0
   )
   private int numericMaxIterations = 20;
   @AIParam(
      key = "reenterHeightOffset",
      description = "Altitude offset above both target altitude and sampled terrain during the high reentry phase before the low flat torpedo approach.",
      min = 0.0
   )
   private double reenterHeightOffset = 50.0;
   @AIParam(
      key = "approachHeightOffset",
      description = "Altitude offset above both target altitude and sampled terrain during the low flat torpedo approach.",
      min = 0.0
   )
   private double approachHeightOffset = 20.0;
   @AIParam(
      key = "nominalAimConeHalfAngleRad",
      description = "Fixed front-cone half-angle used to clamp the flat torpedo nominal aim before terrain and safety probing.",
      min = 0.0,
      max = 3.1416
   )
   private double nominalAimConeHalfAngleRad = Math.toRadians(80.0);
   @AIParam(
      key = "terrainSamplingAimBlend",
      description = "Blend from aircraft front toward the clamped nominal aim when building the flat torpedo terrain-sampling direction.",
      min = 0.0,
      max = 1.0
   )
   private double terrainSamplingAimBlend = 0.55;
   @AIParam(
      key = "phaseAltitudeTolerance",
      description = "Allowed altitude error when deciding that the reentry phase is high enough to transition into the low torpedo approach phase.",
      min = 0.0
   )
   private double phaseAltitudeTolerance = 8.0;
   @AIParam(
      key = "reenterAlignDotThreshold",
      description = "Minimum horizontal nose-to-target dot needed before the torpedo run may leave the high reentry phase and start descending into the low approach.",
      min = -1.0,
      max = 1.0
   )
   private double reenterAlignDotThreshold = 0.25;
   @AIParam(
      key = "turnDeadZoneRadiusScale",
      description = "Scale applied to the estimated minimum turn radius when deciding whether the flat torpedo run has entered an unreachable rear dead zone.",
      min = 0.0
   )
   private double turnDeadZoneRadiusScale = 1.5;
   @AIParam(
      key = "turnDeadZoneRearDotThreshold",
      description = "Horizontal velocity-to-target dot threshold below which the flat torpedo run treats the target as being behind the aircraft for dead-zone abort checks.",
      min = -1.0,
      max = 1.0
   )
   private double turnDeadZoneRearDotThreshold = 0.0;

   @Override
   public FlatCommonIntentConfig common() {
      return this.common;
   }

   @Override
   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   @Override
   public double guidanceLeadTime() {
      return this.guidanceLeadTime;
   }

   @Override
   public AirLinearWeaponLeadProfile weaponLeadProfile() {
      return new AirLinearWeaponLeadProfile(
         this.predictHitTime,
         this.releaseDistanceTolerance,
         this.releaseLateralTolerance,
         this.binaryTolerance,
         this.numericTolerance,
         this.numericGradientStep,
         this.binaryMaxIterations,
         this.numericMaxIterations
      );
   }

   @Override
   public double reenterHeightOffset() {
      return this.reenterHeightOffset;
   }

   @Override
   public double approachHeightOffset() {
      return this.approachHeightOffset;
   }

   @Override
   public double nominalAimConeHalfAngleRad() {
      return this.nominalAimConeHalfAngleRad;
   }

   @Override
   public double terrainSamplingAimBlend() {
      return this.terrainSamplingAimBlend;
   }

   @Override
   public double phaseAltitudeTolerance() {
      return this.phaseAltitudeTolerance;
   }

   @Override
   public double reenterAlignDotThreshold() {
      return this.reenterAlignDotThreshold;
   }

   @Override
   public double turnDeadZoneRadiusScale() {
      return this.turnDeadZoneRadiusScale;
   }

   @Override
   public double turnDeadZoneRearDotThreshold() {
      return this.turnDeadZoneRearDotThreshold;
   }
}
