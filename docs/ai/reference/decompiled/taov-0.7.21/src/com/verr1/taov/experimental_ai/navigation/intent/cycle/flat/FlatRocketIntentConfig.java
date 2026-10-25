package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.weapon.AirBallisticWeaponLeadProfile;

public final class FlatRocketIntentConfig implements FlatImpactWeaponRunProfile {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Cruise speed requested while flying the flat rocket attack run.",
      min = 0.0
   )
   private double desiredSpeed = 68.0;
   @AIParam(
      key = "fallbackLeadTime",
      description = "Fallback prediction time used when precise rocket impact solving is unavailable.",
      min = 0.0
   )
   private double fallbackLeadTime = 2.5;
   @AIParam(
      key = "guidanceLeadTime",
      description = "Target lead time used to build the flat rocket navigation reference point.",
      min = 0.0
   )
   private double guidanceLeadTime = 2.5;
   @AIParam(
      key = "preciseSolveMaxDistance",
      description = "Maximum target distance that still uses precise rocket impact solving. Beyond this range the rocket run uses a coarse forward reference instead.",
      min = 0.0
   )
   private double preciseSolveMaxDistance = 500.0;
   @AIParam(
      key = "farReferenceAheadDistance",
      description = "Forward distance from the aircraft used as the coarse impact reference when the target is too far for precise rocket solving.",
      min = 0.0
   )
   private double farReferenceAheadDistance = 24.0;
   @AIParam(
      key = "releaseAxisTolerance",
      description = "Maximum along-axis intercept error allowed before a rocket release request is emitted.",
      min = 0.0
   )
   private double releaseAxisTolerance = 18.0;
   @AIParam(
      key = "releaseLateralTolerance",
      description = "Maximum lateral intercept error allowed before a rocket release request is emitted.",
      min = 0.0
   )
   private double releaseLateralTolerance = 12.0;
   @AIParam(
      key = "reenterHeightOffset",
      description = "Altitude offset above both target altitude and sampled terrain during the high reentry phase before the low flat rocket approach.",
      min = 0.0
   )
   private double reenterHeightOffset = 50.0;
   @AIParam(
      key = "approachHeightOffset",
      description = "Altitude offset above both target altitude and sampled terrain during the low flat rocket approach.",
      min = 0.0
   )
   private double approachHeightOffset = 30.0;
   @AIParam(
      key = "nominalAimConeHalfAngleRad",
      description = "Fixed front-cone half-angle used to clamp the flat rocket nominal aim before terrain and safety probing.",
      min = 0.0,
      max = 3.1416
   )
   private double nominalAimConeHalfAngleRad = Math.toRadians(80.0);
   @AIParam(
      key = "terrainSamplingAimBlend",
      description = "Blend from aircraft front toward the clamped nominal aim when building the flat rocket terrain-sampling direction.",
      min = 0.0,
      max = 1.0
   )
   private double terrainSamplingAimBlend = 0.55;
   @AIParam(
      key = "phaseAltitudeTolerance",
      description = "Allowed altitude error when deciding that the reentry phase is high enough to transition into the low rocket approach phase.",
      min = 0.0
   )
   private double phaseAltitudeTolerance = 8.0;
   @AIParam(
      key = "reenterAlignDotThreshold",
      description = "Minimum horizontal nose-to-target dot needed before the rocket run may leave the high reentry phase and start descending into the low approach.",
      min = -1.0,
      max = 1.0
   )
   private double reenterAlignDotThreshold = 0.25;
   @AIParam(
      key = "turnDeadZoneRadiusScale",
      description = "Scale applied to the estimated minimum turn radius when deciding whether the flat rocket run has entered an unreachable rear dead zone.",
      min = 0.0
   )
   private double turnDeadZoneRadiusScale = 1.5;
   @AIParam(
      key = "turnDeadZoneRearDotThreshold",
      description = "Horizontal velocity-to-target dot threshold below which the flat rocket run treats the target as being behind the aircraft for dead-zone abort checks.",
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
   public AirBallisticWeaponLeadProfile weaponLeadProfile() {
      return new AirBallisticWeaponLeadProfile(
         this.fallbackLeadTime, this.preciseSolveMaxDistance, this.farReferenceAheadDistance, this.releaseAxisTolerance, this.releaseLateralTolerance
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
