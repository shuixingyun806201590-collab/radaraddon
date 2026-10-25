package com.verr1.taov.experimental_ai.navigation.intent.pursuit;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;

public class FlatPursuitIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Baseline pursuit speed used after a cycle exits and the aircraft settles back into flat chase.",
      min = 0.0,
      importance = 1
   )
   private double desiredSpeed = 70.0;
   @AIParam(
      key = "minimumSpeed",
      description = "Lowest speed pursuit may command while trying to match a fast target from its rear quarter.",
      min = 0.0,
      importance = 1
   )
   private double minimumSpeed = 36.0;
   @AIParam(
      key = "maximumSpeed",
      description = "Highest speed pursuit may command while staying in the flat chase pipeline.",
      min = 0.0,
      importance = 1
   )
   private double maximumSpeed = 98.0;
   @AIParam(
      key = "targetSpeedReferenceBlend",
      description = "Blend factor used to smooth the target horizontal speed sample into the pursuit speed reference.",
      min = 0.0,
      max = 1.0
   )
   private double targetSpeedReferenceBlend = 0.18;
   @AIParam(
      key = "targetSpeedBias",
      description = "Maximum extra speed added on top of the smoothed target speed when pursuit is trying to catch back up to the impact line.",
      min = 0.0
   )
   private double targetSpeedBias = 12.0;
   @AIParam(
      key = "speedProjectionDistance",
      description = "Projected distance band used to interpolate slowdown and catch-up speed corrections from the signed closing error.",
      min = 1.0
   )
   private double speedProjectionDistance = 60.0;
   @AIParam(
      key = "aimLookaheadRatio",
      description = "Multiplier applied to the weapon reference time when building the nominal flat chase point.",
      min = 0.0
   )
   private double aimLookaheadRatio = 1.5;
   @AIParam(
      key = "pursuitHeightOffset",
      description = "Low-altitude offset held above both target altitude and sampled terrain during pursuit.",
      min = 0.0,
      importance = 1
   )
   private double pursuitHeightOffset = 24.0;
   @AIParam(
      key = "minimumFireDistance",
      description = "Minimum distance floor used when estimating the flat firing reference distance.",
      min = 0.0
   )
   private double minimumFireDistance = 30.0;
   @AIParam(
      key = "unsafeBreakDistance",
      description = "Immediate break distance. If the live impact distance falls below this value pursuit abandons the line and breaks away.",
      min = 0.0,
      importance = 1
   )
   private double unsafeBreakDistance = 70.0;
   @AIParam(
      key = "directAttackOnlyLambda",
      description = "Lambda threshold below which pursuit is locked to direct flat attack and may not enter the climb cycle.",
      min = 0.0,
      importance = 1
   )
   private double directAttackOnlyLambda = 0.20408163265306123;
   @AIParam(
      key = "tailEnableLambda",
      description = "Lambda threshold above which tail-bias pursuit is allowed. Below it pursuit remains direct even when cycle is still allowed.",
      min = 0.0,
      importance = 1
   )
   private double tailEnableLambda = 0.30612244897959184;
   @AIParam(
      key = "goodGeometryHalfAngleRad",
      description = "Half-angle of the rear-sector geometry band centered on the opposite of the target velocity direction.",
      min = 0.0,
      max = 3.15,
      importance = 1
   )
   private double goodGeometryHalfAngleRad = Math.toRadians(60.0);
   @AIParam(
      key = "badGeometryTicksBeforeDirect",
      description = "Ticks spent outside the rear geometry band before pursuit locks into direct attack until the next successful release.",
      min = 1.0,
      importance = 1
   )
   private int badGeometryTicksBeforeDirect = 60;
   @AIParam(
      key = "cycleEnterFactorSlow",
      description = "Enter-climb distance factor used when lambda is below one. Pursuit cycles once the live distance falls below factor times d_ref.",
      min = 0.0,
      max = 1.0
   )
   private double cycleEnterFactorSlow = 0.85;
   @AIParam(
      key = "cycleEnterFactorFast",
      description = "Enter-climb distance factor used when lambda is at least one. Pursuit cycles once the live distance falls below factor times d_ref.",
      min = 0.0,
      max = 1.0
   )
   private double cycleEnterFactorFast = 0.7;
   @AIParam(
      key = "reenterDistanceFactorSlow",
      description = "Re-enter distance factor used for slow targets before the mu-based reduction starts to apply.",
      min = 1.0,
      importance = 1
   )
   private double reenterDistanceFactorSlow = 1.5;
   @AIParam(
      key = "reenterDistanceFactorFast",
      description = "Re-enter distance factor used for fast targets after the mu-based reduction has fully applied.",
      min = 1.0,
      importance = 1
   )
   private double reenterDistanceFactorFast = 1.0;
   @AIParam(
      key = "reenterDistanceMuStart",
      description = "Mu threshold where the re-enter distance factor starts shrinking. Mu is targetSpeedReference divided by maximumSpeed.",
      min = 0.0,
      max = 1.0
   )
   private double reenterDistanceMuStart = 0.45;
   @AIParam(
      key = "reenterDistanceMuFull",
      description = "Mu threshold where the re-enter distance factor has fully shrunk to the fast-target value.",
      min = 0.0,
      max = 1.0
   )
   private double reenterDistanceMuFull = 0.9;
   @AIParam(
      key = "positioningEnterClosingError",
      description = "Negative signed-closing-error magnitude required before compression ticks start building toward a climb cycle.",
      min = 0.0
   )
   private double positioningEnterClosingError = 10.0;
   @AIParam(
      key = "compressionErrorStep",
      description = "Minimum extra negative closing-error step between ticks that still counts as worsening compression.",
      min = 0.0
   )
   private double compressionErrorStep = 0.75;
   @AIParam(
      key = "positioningStablePitchRad",
      description = "Maximum absolute pitch angle still treated as stable flat pursuit while compression is being observed.",
      min = 0.0,
      max = 1.57
   )
   private double positioningStablePitchRad = Math.toRadians(10.0);
   @AIParam(
      key = "positioningMaxFrontAngleRad",
      description = "Maximum front-angle between the aircraft nose and the impact line that still qualifies for building compression ticks.",
      min = 0.0,
      max = 3.15
   )
   private double positioningMaxFrontAngleRad = Math.toRadians(72.0);
   @AIParam(
      key = "positioningTrackBlend",
      description = "Blend weight from the current horizontal motion direction toward the target-track cycle heading during climb.",
      min = 0.0,
      max = 1.0
   )
   private double positioningTrackBlend = 0.35;
   @AIParam(
      key = "positioningExtendAwayBlend",
      description = "Blend weight from the current horizontal motion direction toward the target-track cycle heading during extend.",
      min = 0.0,
      max = 1.0
   )
   private double positioningExtendAwayBlend = 1.0;
   @AIParam(
      key = "positioningBackAngleSlowRad",
      description = "Back-angle used for climb and extend against slow targets before the mu-based reduction starts. Pi means pure rear-track extension.",
      min = 0.0,
      max = 3.15,
      importance = 1
   )
   private double positioningBackAngleSlowRad = Math.toRadians(120.0);
   @AIParam(
      key = "positioningBackAngleFastRad",
      description = "Back-angle used for climb and extend against fast targets after the mu-based reduction fully applies. Smaller values keep more side component.",
      min = 0.0,
      max = 3.15,
      importance = 1
   )
   private double positioningBackAngleFastRad = Math.toRadians(90.0);
   @AIParam(
      key = "positioningBackAngleMuStart",
      description = "Mu threshold where the cycle back-angle starts shrinking from the slow-target value toward the fast-target value.",
      min = 0.0,
      max = 1.0
   )
   private double positioningBackAngleMuStart = 0.2;
   @AIParam(
      key = "positioningBackAngleMuFull",
      description = "Mu threshold where the cycle back-angle has fully reached the fast-target value.",
      min = 0.0,
      max = 1.0
   )
   private double positioningBackAngleMuFull = 0.75;
   @AIParam(
      key = "positioningClimbHeightGain",
      description = "Extra altitude above flat pursuit that the climb phase tries to gain before extending.",
      min = 0.0
   )
   private double positioningClimbHeightGain = 0.0;
   @AIParam(
      key = "positioningClimbSlope",
      description = "Minimum upward vertical component enforced during the climb phase.",
      min = 0.0,
      max = 1.0
   )
   private double positioningClimbSlope = 0.88;
   @AIParam(
      key = "positioningMinClimbTicks",
      description = "Minimum number of ticks that the aircraft remains in climb before it may level into extend.",
      min = 0.0
   )
   private int positioningMinClimbTicks = 28;
   @AIParam(
      key = "positioningMaxClimbTicks",
      description = "Maximum number of ticks that the aircraft remains in climb before it must enter extend.",
      min = 1.0
   )
   private int positioningMaxClimbTicks = 160;
   @AIParam(
      key = "positioningCompressionTicks",
      description = "Compression ticks required before a fast target may force an early climb cycle.",
      min = 1.0
   )
   private int positioningCompressionTicks = 6;
   @AIParam(
      key = "positioningMaxClimbCycles",
      description = "Maximum climb attempts allowed before pursuit locks into direct attack until the next successful release.",
      min = 0.0
   )
   private int positioningMaxClimbCycles = 2;
   @AIParam(
      key = "positioningMaxTicks",
      description = "Maximum total ticks pursuit may spend across climb and extend before giving up and breaking away.",
      min = 1.0
   )
   private int positioningMaxTicks = 480;
   @AIParam(
      key = "postPositioningHoldTicks",
      description = "Short settling window after extend returns to flat pursuit during which slowdown remains conservative.",
      min = 0.0
   )
   private int postPositioningHoldTicks = 20;
   @AIParam(
      key = "postPositioningSpeedMargin",
      description = "Speed margin kept below the target speed during the short settling window after a cycle exits.",
      min = 0.0
   )
   private double postPositioningSpeedMargin = 5.0;
   @AIParam(
      key = "tailPursuitBiasBeta",
      description = "Scale beta applied to the direct-impact angle when pursuit expands the same-side tail bias.",
      min = 0.0
   )
   private double tailPursuitBiasBeta = 0.7;
   @AIParam(
      key = "tailPursuitBiasMinTargetSpeed",
      description = "Minimum target horizontal speed required before tail bias is applied.",
      min = 0.0
   )
   private double tailPursuitBiasMinTargetSpeed = 10.0;
   @AIParam(
      key = "breakTrackAngleRad",
      description = "Rear-side break angle measured from the target velocity direction when pursuit gives up and breaks away.",
      min = 0.0,
      max = 3.15
   )
   private double breakTrackAngleRad = Math.toRadians(135.0);
   @AIParam(
      key = "returnTurnRadiusScale",
      description = "Scale applied to the minimum-speed turn radius when testing whether the current impact point is inside the loss cone.",
      min = 0.0
   )
   private double returnTurnRadiusScale = 1.0;
   @AIParam(
      key = "catchupDiveStart",
      description = "Altitude surplus above the pursuit target altitude before flat pursuit starts adding stronger nose-down correction.",
      min = 0.0
   )
   private double catchupDiveStart = 8.0;
   @AIParam(
      key = "catchupDiveBand",
      description = "Altitude surplus band over which pursuit ramps toward its stronger catch-up dive correction.",
      min = 1.0
   )
   private double catchupDiveBand = 36.0;
   @AIParam(
      key = "maxCatchupDiveSlope",
      description = "Maximum downward vertical component used while catching back down to the flat target altitude.",
      min = 0.0
   )
   private double maxCatchupDiveSlope = 1.4;

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public double minimumSpeed() {
      return this.minimumSpeed;
   }

   public double maximumSpeed() {
      return this.maximumSpeed;
   }

   public double targetSpeedReferenceBlend() {
      return this.targetSpeedReferenceBlend;
   }

   public double targetSpeedBias() {
      return this.targetSpeedBias;
   }

   public double speedProjectionDistance() {
      return this.speedProjectionDistance;
   }

   public double aimLookaheadRatio() {
      return this.aimLookaheadRatio;
   }

   public double referenceDistanceLeadTime() {
      return 1.5;
   }

   public double pursuitHeightOffset() {
      return this.pursuitHeightOffset;
   }

   public double minimumFireDistance() {
      return this.minimumFireDistance;
   }

   public double unsafeBreakDistance() {
      return this.unsafeBreakDistance;
   }

   public double directAttackOnlyLambda() {
      return this.directAttackOnlyLambda;
   }

   public double tailEnableLambda() {
      return this.tailEnableLambda;
   }

   public double goodGeometryHalfAngleRad() {
      return this.goodGeometryHalfAngleRad;
   }

   public int badGeometryTicksBeforeDirect() {
      return this.badGeometryTicksBeforeDirect;
   }

   public double cycleEnterFactorSlow() {
      return this.cycleEnterFactorSlow;
   }

   public double cycleEnterFactorFast() {
      return this.cycleEnterFactorFast;
   }

   public double reenterDistanceFactorSlow() {
      return this.reenterDistanceFactorSlow;
   }

   public double reenterDistanceFactorFast() {
      return this.reenterDistanceFactorFast;
   }

   public double reenterDistanceMuStart() {
      return this.reenterDistanceMuStart;
   }

   public double reenterDistanceMuFull() {
      return this.reenterDistanceMuFull;
   }

   public double positioningEnterClosingError() {
      return this.positioningEnterClosingError;
   }

   public double compressionErrorStep() {
      return this.compressionErrorStep;
   }

   public double positioningStablePitchRad() {
      return this.positioningStablePitchRad;
   }

   public double positioningMaxFrontAngleRad() {
      return this.positioningMaxFrontAngleRad;
   }

   public double positioningTrackBlend() {
      return this.positioningTrackBlend;
   }

   public double positioningExtendAwayBlend() {
      return this.positioningExtendAwayBlend;
   }

   public double positioningBackAngleSlowRad() {
      return this.positioningBackAngleSlowRad;
   }

   public double positioningBackAngleFastRad() {
      return this.positioningBackAngleFastRad;
   }

   public double positioningBackAngleMuStart() {
      return this.positioningBackAngleMuStart;
   }

   public double positioningBackAngleMuFull() {
      return this.positioningBackAngleMuFull;
   }

   public double positioningClimbHeightGain() {
      return this.positioningClimbHeightGain;
   }

   public double positioningClimbSlope() {
      return this.positioningClimbSlope;
   }

   public int positioningMinClimbTicks() {
      return this.positioningMinClimbTicks;
   }

   public int positioningMaxClimbTicks() {
      return this.positioningMaxClimbTicks;
   }

   public int positioningCompressionTicks() {
      return this.positioningCompressionTicks;
   }

   public int positioningMaxClimbCycles() {
      return this.positioningMaxClimbCycles;
   }

   public int positioningMaxTicks() {
      return this.positioningMaxTicks;
   }

   public int postPositioningHoldTicks() {
      return this.postPositioningHoldTicks;
   }

   public double postPositioningSpeedMargin() {
      return this.postPositioningSpeedMargin;
   }

   public double tailPursuitBiasBeta() {
      return this.tailPursuitBiasBeta;
   }

   public double tailPursuitBiasMinTargetSpeed() {
      return this.tailPursuitBiasMinTargetSpeed;
   }

   public double breakTrackAngleRad() {
      return this.breakTrackAngleRad;
   }

   public double returnTurnRadiusScale() {
      return this.returnTurnRadiusScale;
   }

   public double catchupDiveStart() {
      return this.catchupDiveStart;
   }

   public double catchupDiveBand() {
      return this.catchupDiveBand;
   }

   public double maxCatchupDiveSlope() {
      return this.maxCatchupDiveSlope;
   }
}
