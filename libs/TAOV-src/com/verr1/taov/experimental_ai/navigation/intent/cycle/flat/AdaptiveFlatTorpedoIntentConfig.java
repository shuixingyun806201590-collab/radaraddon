package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.weapon.AirLinearWeaponLeadProfile;

public final class AdaptiveFlatTorpedoIntentConfig implements AdaptiveFlatLinearWeaponProfile {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Cruise speed requested while flying the adaptive flat torpedo attack.",
      min = 0.0
   )
   private double desiredSpeed = 64.0;
   @AIParam(
      key = "predictHitTime",
      description = "Preview time horizon used to build the adaptive torpedo reference before solving the final release moment.",
      min = 0.0
   )
   private double predictHitTime = 10.0;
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
      description = "Altitude offset above both target altitude and sampled terrain while aligning toward the beam pivot.",
      min = 0.0
   )
   private double reenterHeightOffset = 50.0;
   @AIParam(
      key = "approachHeightOffset",
      description = "Altitude offset above both target altitude and sampled terrain during the direct torpedo attack run.",
      min = 0.0
   )
   private double approachHeightOffset = 30.0;
   @AIParam(
      key = "phaseAltitudeTolerance",
      description = "Allowed altitude error while holding the higher beam-align lane above target and terrain.",
      min = 0.0
   )
   private double phaseAltitudeTolerance = 8.0;
   @AIParam(
      key = "reenterAlignDotThreshold",
      description = "Minimum horizontal nose-to-pivot dot used before the beam-align phase is allowed to descend from its higher lane.",
      min = -1.0,
      max = 1.0
   )
   private double reenterAlignDotThreshold = 0.2;
   @AIParam(
      key = "turnDeadZoneRadiusScale",
      description = "Scale applied to the estimated minimum turn radius when deciding whether the torpedo attack has entered an unreachable rear dead zone.",
      min = 0.0
   )
   private double turnDeadZoneRadiusScale = 1.5;
   @AIParam(
      key = "turnDeadZoneRearDotThreshold",
      description = "Horizontal velocity-to-target dot threshold below which the torpedo attack treats the target as being behind the aircraft for dead-zone abort checks.",
      min = -1.0,
      max = 1.0
   )
   private double turnDeadZoneRearDotThreshold = 0.0;
   @AIParam(
      key = "beamMinTargetSpeed",
      description = "Minimum target horizontal speed required before the aircraft attempts a side-entry beam alignment instead of immediately going direct.",
      min = 0.0
   )
   private double beamMinTargetSpeed = 8.0;
   @AIParam(
      key = "pivotSideDistance",
      description = "Desired side offset from the target track while aligning for a beam torpedo entry.",
      min = 0.0
   )
   private double pivotSideDistance = 400.0;
   @AIParam(
      key = "pivotReachRadius",
      description = "Horizontal capture radius around the moving pivot point. Reaching this radius immediately flips the intent into direct attack.",
      min = 0.0
   )
   private double pivotReachRadius = 42.0;
   @AIParam(
      key = "entryAngleToTrackRad",
      description = "Desired horizontal entry angle from the target track when the attack leaves beam-align and turns direct. Larger angles produce a more side-on attack; smaller angles produce a shallower cut-in.",
      min = 0.01,
      max = 1.5533
   )
   private double entryAngleToTrackRad = Math.toRadians(120.0);
   @AIParam(
      key = "pivotMaxAheadDistance",
      description = "Maximum ahead-of-target distance used when building the dynamic beam pivot.",
      min = 0.0
   )
   private double pivotMaxAheadDistance = 260.0;
   @AIParam(
      key = "beamSideCorrectionGain",
      description = "Gain applied to the side-distance correction that nudges the nominal beam-align aim outward or inward relative to the selected target side.",
      min = 0.0
   )
   private double beamSideCorrectionGain = 1.0;
   @AIParam(
      key = "beamSideErrorBand",
      description = "Side-distance error band over which the beam-align side correction saturates.",
      min = 1.0
   )
   private double beamSideErrorBand = 120.0;
   @AIParam(
      key = "beamAlignTimeoutTicks",
      description = "Maximum time the aircraft may spend trying to reach the beam pivot before it gives up and attacks directly.",
      min = 1.0
   )
   private int beamAlignTimeoutTicks = 400;
   @AIParam(
      key = "targetTurnLeakThresholdRad",
      description = "Per-tick target horizontal turn-rate threshold above which the beam-align leak counter grows.",
      min = 0.0,
      max = 3.1416
   )
   private double targetTurnLeakThresholdRad = Math.toRadians(0.75);
   @AIParam(
      key = "turnLeakIncrement",
      description = "Amount added to the beam-align leak counter whenever the target turn rate stays above the leak threshold.",
      min = 0.0
   )
   private double turnLeakIncrement = 1.0;
   @AIParam(
      key = "turnLeakDecay",
      description = "Amount removed from the beam-align leak counter whenever the target turn rate falls back below the leak threshold.",
      min = 0.0
   )
   private double turnLeakDecay = 0.35;
   @AIParam(
      key = "turnLeakThreshold",
      description = "Beam-align leak threshold that forces the intent to abandon the side-entry plan and switch to direct attack.",
      min = 0.0
   )
   private double turnLeakThreshold = 36.0;
   @AIParam(
      key = "nominalAimConeHalfAngleRad",
      description = "Fixed front-cone half-angle used to clamp the adaptive torpedo nominal aim before passability and terrain probing, keeping the chase direction out of rearward or steeply diving quadrants.",
      min = 0.0,
      max = 3.1416
   )
   private double nominalAimConeHalfAngleRad = Math.toRadians(80.0);
   @AIParam(
      key = "terrainSamplingAimBlend",
      description = "Blend from aircraft front toward the clamped nominal aim when building the terrain-sampling direction. Lower values keep the probe spine closer to aircraft front.",
      min = 0.0,
      max = 1.0
   )
   private double terrainSamplingAimBlend = 0.55;
   @AIParam(
      key = "directReleaseAlignDotThreshold",
      description = "Minimum horizontal front-to-lead dot required before the direct torpedo attack phase may emit a release request. This prevents immediate release on the same heading that was still carrying the aircraft into the beam pivot.",
      min = -1.0,
      max = 1.0
   )
   private double directReleaseAlignDotThreshold = 0.8;

   @Override
   public FlatCommonIntentConfig common() {
      return this.common;
   }

   @Override
   public double desiredSpeed() {
      return this.desiredSpeed;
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

   @Override
   public double beamMinTargetSpeed() {
      return this.beamMinTargetSpeed;
   }

   @Override
   public double pivotSideDistance() {
      return this.pivotSideDistance;
   }

   @Override
   public double pivotReachRadius() {
      return this.pivotReachRadius;
   }

   @Override
   public double entryAngleToTrackRad() {
      return this.entryAngleToTrackRad;
   }

   @Override
   public double pivotMaxAheadDistance() {
      return this.pivotMaxAheadDistance;
   }

   @Override
   public double beamSideCorrectionGain() {
      return this.beamSideCorrectionGain;
   }

   @Override
   public double beamSideErrorBand() {
      return this.beamSideErrorBand;
   }

   @Override
   public int beamAlignTimeoutTicks() {
      return this.beamAlignTimeoutTicks;
   }

   @Override
   public double targetTurnLeakThresholdRad() {
      return this.targetTurnLeakThresholdRad;
   }

   @Override
   public double turnLeakIncrement() {
      return this.turnLeakIncrement;
   }

   @Override
   public double turnLeakDecay() {
      return this.turnLeakDecay;
   }

   @Override
   public double turnLeakThreshold() {
      return this.turnLeakThreshold;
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
   public double directReleaseAlignDotThreshold() {
      return this.directReleaseAlignDotThreshold;
   }
}
