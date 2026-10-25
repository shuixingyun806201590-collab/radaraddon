package com.verr1.taov.experimental_ai.navigation.intent.cycle.dive;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.weapon.AirBallisticWeaponLeadProfile;

public final class DiveBombIntentConfig implements DiveWeaponRunProfile {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Cruise speed requested while building and flying the dive bomb run.",
      min = 0.0,
      importance = 1
   )
   private double desiredSpeed = 70.0;
   @AIParam(
      key = "fallbackLeadTime",
      description = "Fallback prediction time used when ballistic impact estimation is unavailable.",
      min = 0.0
   )
   private double fallbackLeadTime = 2.5;
   @AIParam(
      key = "guidanceLeadTime",
      description = "Target lead time used to build the dive bomb navigation reference point.",
      min = 0.0
   )
   private double guidanceLeadTime = 2.5;
   @AIParam(
      key = "preciseSolveMaxDistance",
      description = "Maximum target distance that still uses precise ballistic impact solving. Beyond this range the dive run uses a coarse forward reference instead.",
      min = 0.0
   )
   private double preciseSolveMaxDistance = 500.0;
   @AIParam(
      key = "farReferenceAheadDistance",
      description = "Forward distance from the aircraft used as the coarse impact reference when the target is too far for precise ballistic solving.",
      min = 0.0
   )
   private double farReferenceAheadDistance = 24.0;
   @AIParam(
      key = "releaseAxisTolerance",
      description = "Maximum along-axis intercept error allowed before a dive bomb release request is emitted.",
      min = 0.0
   )
   private double releaseAxisTolerance = 18.0;
   @AIParam(
      key = "releaseLateralTolerance",
      description = "Maximum lateral intercept error allowed before a dive bomb release request is emitted.",
      min = 0.0
   )
   private double releaseLateralTolerance = 12.0;
   @AIParam(
      key = "reenterHeightOffset",
      description = "Altitude offset above both target altitude and sampled terrain during the high reentry phase before committing into the dive.",
      min = 0.0,
      importance = 1
   )
   private double reenterHeightOffset = 330.0;
   @AIParam(
      key = "nominalAimConeHalfAngleRad",
      description = "Fixed front-cone half-angle used to clamp the dive bomb nominal aim before terrain and safety probing.",
      min = 0.0,
      max = 3.1416
   )
   private double nominalAimConeHalfAngleRad = Math.toRadians(80.0);
   @AIParam(
      key = "terrainSamplingAimBlend",
      description = "Blend from aircraft front toward the clamped nominal aim when building the dive bomb terrain-sampling direction.",
      min = 0.0,
      max = 1.0
   )
   private double terrainSamplingAimBlend = 0.55;
   @AIParam(
      key = "reenterAlignDotThreshold",
      description = "Minimum horizontal nose-to-target dot needed before the dive run may leave the high reentry phase and commit into the dive.",
      min = -1.0,
      max = 1.0
   )
   private double reenterAlignDotThreshold = 0.3;
   @AIParam(
      key = "preDiveAlignDotThreshold",
      description = "Minimum horizontal nose-to-lead dot needed before the pre-dive alignment phase may enter final impact-feedback dive.",
      min = -1.0,
      max = 1.0
   )
   private double preDiveAlignDotThreshold = 0.95;
   @AIParam(
      key = "commitDistance",
      description = "Maximum horizontal distance to the target at which the dive run may leave the high reentry phase and commit into the dive.",
      min = 0.0,
      importance = 1
   )
   private double commitDistance = 200.0;
   @AIParam(
      key = "turnDeadZoneRadiusScale",
      description = "Scale applied to the estimated minimum turn radius when deciding whether the target reference has entered the dive run loss cone.",
      min = 0.0,
      importance = 1
   )
   private double turnDeadZoneRadiusScale = 1.3;
   @AIParam(
      key = "turnDeadZoneRearDotThreshold",
      description = "Rearward dot threshold below which the target reference is considered far enough behind the aircraft to start the dive run loss cone test.",
      min = -1.0,
      max = 1.0
   )
   private double turnDeadZoneRearDotThreshold = 0.15;
   @AIParam(
      key = "diveOvershootAbortDistance",
      description = "Abort the final dive when the bomb impact point has overshot the lead reference by more than this forward distance.",
      min = 0.0
   )
   private double diveOvershootAbortDistance = 40.0;
   @AIParam(
      key = "divePitchCorrectionGain",
      description = "Gain applied to the signed bomb impact range error angle while steering dive pitch.",
      min = 0.0
   )
   private double divePitchCorrectionGain = 1.0;
   @AIParam(
      key = "divePitchCorrectionMaxRad",
      description = "Maximum pitch correction applied by the bomb impact-feedback dive controller, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double divePitchCorrectionMaxRad = Math.toRadians(35.0);
   @AIParam(
      key = "maximumDivePitchRad",
      description = "Maximum nose-down pitch the bomb dive guidance may request, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double maximumDivePitchRad = Math.toRadians(75.0);
   @AIParam(
      key = "diveAbortTerrainClearance",
      description = "Abort the dive when aircraft altitude is at or below max(sampled terrain, target Y) plus this clearance.",
      min = 0.0,
      importance = 1
   )
   private double diveAbortTerrainClearance = 50.0;
   @AIParam(
      key = "minimumReleaseDivePitchRad",
      description = "Minimum nose-down pitch required before the dive bomb run may emit a release request, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double minimumReleaseDivePitchRad = Math.toRadians(10.0);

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

   public double fallbackLeadTime() {
      return this.fallbackLeadTime;
   }

   public double preciseSolveMaxDistance() {
      return this.preciseSolveMaxDistance;
   }

   public double farReferenceAheadDistance() {
      return this.farReferenceAheadDistance;
   }

   public double releaseAxisTolerance() {
      return this.releaseAxisTolerance;
   }

   public double releaseLateralTolerance() {
      return this.releaseLateralTolerance;
   }

   @Override
   public double reenterHeightOffset() {
      return this.reenterHeightOffset;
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
   public double reenterAlignDotThreshold() {
      return this.reenterAlignDotThreshold;
   }

   @Override
   public double preDiveAlignDotThreshold() {
      return this.preDiveAlignDotThreshold;
   }

   @Override
   public double commitDistance() {
      return this.commitDistance;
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
   public double diveOvershootAbortDistance() {
      return this.diveOvershootAbortDistance;
   }

   @Override
   public double divePitchCorrectionGain() {
      return this.divePitchCorrectionGain;
   }

   @Override
   public double divePitchCorrectionMaxRad() {
      return this.divePitchCorrectionMaxRad;
   }

   @Override
   public double maximumDivePitchRad() {
      return this.maximumDivePitchRad;
   }

   @Override
   public double diveAbortTerrainClearance() {
      return this.diveAbortTerrainClearance;
   }

   @Override
   public double minimumReleaseDivePitchRad() {
      return this.minimumReleaseDivePitchRad;
   }

   @Override
   public AirBallisticWeaponLeadProfile weaponLeadProfile() {
      return new AirBallisticWeaponLeadProfile(
         this.fallbackLeadTime, this.preciseSolveMaxDistance, this.farReferenceAheadDistance, this.releaseAxisTolerance, this.releaseLateralTolerance
      );
   }
}
