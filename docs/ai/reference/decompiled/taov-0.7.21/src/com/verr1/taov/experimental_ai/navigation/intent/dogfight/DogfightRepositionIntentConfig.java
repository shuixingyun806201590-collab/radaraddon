package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.Air3DTerrainCorrection;

public final class DogfightRepositionIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIModule("terrain3dCorrection")
   private final Air3DTerrainCorrection terrain3dCorrection = new Air3DTerrainCorrection();
   @AIParam(
      key = "desiredSpeed",
      description = "Baseline speed commanded while dogfight reposition is active.",
      min = 0.0
   )
   private double desiredSpeed = 100.0;
   @AIParam(
      key = "turnRateScale",
      description = "Optional turn-limiter scale override used while dogfight reposition is active. Set below 0 to keep the navigation limiter default.",
      min = -1.0,
      max = 2.0
   )
   private double turnRateScale = 0.8;
   @AIParam(
      key = "repositionHeightOffset",
      description = "Preferred height kept above the current target while repositioning.",
      min = 0.0
   )
   private double repositionHeightOffset = 24.0;
   @AIParam(
      key = "minimumRepositionAgl",
      description = "Minimum above-ground height maintained while repositioning.",
      min = 0.0
   )
   private double minimumRepositionAgl = 34.0;
   @AIParam(
      key = "directToTargetWeight",
      description = "Weight of direct target line while DIRECT_CHASE is active.",
      min = 0.0
   )
   private double directToTargetWeight = 0.7;
   @AIParam(
      key = "directTrackWeight",
      description = "Weight of target track tangent while DIRECT_CHASE is active.",
      min = 0.0
   )
   private double directTrackWeight = 0.2;
   @AIParam(
      key = "directMotionWeight",
      description = "Weight of self-motion continuity while DIRECT_CHASE is active.",
      min = 0.0
   )
   private double directMotionWeight = 0.15;
   @AIParam(
      key = "directChaseMaxTicks",
      description = "Maximum time spent in DIRECT_CHASE before near-range same-turn geometry may escalate into TWO_CIRCLE_CONVERT.",
      min = 0.0
   )
   private int directChaseMaxTicks = 28;
   @AIParam(
      key = "directChaseConvertDistanceMul",
      description = "DIRECT_CHASE may convert after max duration only if distance is below this many turn radii.",
      min = 0.1
   )
   private double directChaseConvertDistanceMul = 2.2;
   @AIParam(
      key = "stalemateDistanceMinMul",
      description = "Lower turn-radius bound for detecting one-circle stalemate geometry.",
      min = 0.1
   )
   private double stalemateDistanceMinMul = 0.5;
   @AIParam(
      key = "stalemateDistanceMaxMul",
      description = "Upper turn-radius bound for detecting one-circle stalemate geometry.",
      min = 0.1
   )
   private double stalemateDistanceMaxMul = 6.0;
   @AIParam(
      key = "stalemateClosureAbsMul",
      description = "Absolute closure below desiredSpeed multiplied by this factor is treated as low-closure stalemate motion.",
      min = 0.0
   )
   private double stalemateClosureAbsMul = 0.4;
   @AIParam(
      key = "stalemateFrontDotMin",
      description = "Lower front-dot bound of the awkward side-front bearing band used for one-circle stalemate detection.",
      min = -1.0,
      max = 1.0
   )
   private double stalemateFrontDotMin = -0.85;
   @AIParam(
      key = "stalemateFrontDotMax",
      description = "Upper front-dot bound of the awkward side-front bearing band used for one-circle stalemate detection.",
      min = -1.0,
      max = 1.0
   )
   private double stalemateFrontDotMax = 0.35;
   @AIParam(
      key = "stalemateLosRateMul",
      description = "LOS-rate threshold, expressed as a multiple of the reference turn rate, required before low-closure same-turn geometry is treated as a real stalemate.",
      min = 0.0
   )
   private double stalemateLosRateMul = 0.35;
   @AIParam(
      key = "stalemateEnterTicks",
      description = "Consecutive stalemate ticks required before reposition switches from DIRECT_CHASE into TWO_CIRCLE_CONVERT.",
      min = 0.0
   )
   private int stalemateEnterTicks = 8;
   @AIParam(
      key = "turnSignAimScale",
      description = "Scale applied to the current self-to-target angle before generating the signed turn command.",
      min = 0.0
   )
   private double turnSignAimScale = 1.0;
   @AIParam(
      key = "turnSignAimMaxDeg",
      description = "Upper bound in degrees applied to the signed turn command generated from the self-to-target angle.",
      min = 1.0,
      max = 179.0
   )
   private double turnSignAimMaxDeg = 120.0;
   @AIParam(
      key = "convertSideDistanceMul",
      description = "Two-circle conversion lateral offset expressed in turn-radius units.",
      min = 0.0
   )
   private double convertSideDistanceMul = 1.45;
   @AIParam(
      key = "convertBackDistanceMul",
      description = "Two-circle conversion back offset expressed in turn-radius units.",
      min = 0.0
   )
   private double convertBackDistanceMul = 0.65;
   @AIParam(
      key = "convertCenterDistanceMul",
      description = "Lateral offset, in turn-radius units, used to place the virtual center that defines the two-circle tangent.",
      min = 0.1
   )
   private double convertCenterDistanceMul = 1.35;
   @AIParam(
      key = "convertHeightOffset",
      description = "Preferred height offset above the target while entering a two-circle conversion pocket.",
      min = 0.0
   )
   private double convertHeightOffset = 18.0;
   @AIParam(
      key = "convertVerticalBlend",
      description = "Blend from planar two-circle join direction toward the full 3D join point while conversion is active.",
      min = 0.0,
      max = 1.0
   )
   private double convertVerticalBlend = 0.2;
   @AIParam(
      key = "convertJoinWeight",
      description = "Weight of the join-point direction while TWO_CIRCLE_CONVERT is active.",
      min = 0.0
   )
   private double convertJoinWeight = 0.45;
   @AIParam(
      key = "convertTangentWeight",
      description = "Weight of the virtual tangent direction while TWO_CIRCLE_CONVERT is active.",
      min = 0.0
   )
   private double convertTangentWeight = 0.4;
   @AIParam(
      key = "convertMotionWeight",
      description = "Weight of self-motion continuity while TWO_CIRCLE_CONVERT is active.",
      min = 0.0
   )
   private double convertMotionWeight = 0.2;
   @AIParam(
      key = "convertBackWeight",
      description = "Weight of target back-track extension while TWO_CIRCLE_CONVERT is active.",
      min = 0.0
   )
   private double convertBackWeight = 0.1;
   @AIParam(
      key = "minimumConvertTicks",
      description = "Minimum time spent in TWO_CIRCLE_CONVERT before reposition may fall back to DIRECT_CHASE.",
      min = 0.0
   )
   private int minimumConvertTicks = 12;
   @AIParam(
      key = "convertExitFrontDot",
      description = "If front-dot rises above this value during two-circle conversion, the geometry is considered recovered enough to return to DIRECT_CHASE.",
      min = -1.0,
      max = 1.0
   )
   private double convertExitFrontDot = 0.45;
   @AIParam(
      key = "convertExitDistanceMul",
      description = "TWO_CIRCLE_CONVERT may release back to DIRECT_CHASE once distance exceeds this many turn radii and minimum duration has elapsed.",
      min = 0.1
   )
   private double convertExitDistanceMul = 2.35;
   @AIParam(
      key = "convertExitClosureAbsMul",
      description = "Absolute closure below desiredSpeed multiplied by this factor is treated as effectively neutral when checking whether TWO_CIRCLE_CONVERT may release.",
      min = 0.0
   )
   private double convertExitClosureAbsMul = 0.16;

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public Air3DTerrainCorrection terrain3dCorrection() {
      return this.terrain3dCorrection;
   }

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public double turnRateScale() {
      return this.turnRateScale < 0.0 ? Double.NaN : this.turnRateScale;
   }

   public double repositionHeightOffset() {
      return this.repositionHeightOffset;
   }

   public double minimumRepositionAgl() {
      return this.minimumRepositionAgl;
   }

   public double directToTargetWeight() {
      return this.directToTargetWeight;
   }

   public double directTrackWeight() {
      return this.directTrackWeight;
   }

   public double directMotionWeight() {
      return this.directMotionWeight;
   }

   public int directChaseMaxTicks() {
      return this.directChaseMaxTicks;
   }

   public double directChaseConvertDistanceMul() {
      return this.directChaseConvertDistanceMul;
   }

   public double stalemateDistanceMinMul() {
      return this.stalemateDistanceMinMul;
   }

   public double stalemateDistanceMaxMul() {
      return this.stalemateDistanceMaxMul;
   }

   public double stalemateClosureAbsMul() {
      return this.stalemateClosureAbsMul;
   }

   public double stalemateFrontDotMin() {
      return this.stalemateFrontDotMin;
   }

   public double stalemateFrontDotMax() {
      return this.stalemateFrontDotMax;
   }

   public double stalemateLosRateMul() {
      return this.stalemateLosRateMul;
   }

   public int stalemateEnterTicks() {
      return this.stalemateEnterTicks;
   }

   public double turnSignAimScale() {
      return this.turnSignAimScale;
   }

   public double turnSignAimMaxRad() {
      return Math.toRadians(this.turnSignAimMaxDeg);
   }

   public double convertSideDistanceMul() {
      return this.convertSideDistanceMul;
   }

   public double convertBackDistanceMul() {
      return this.convertBackDistanceMul;
   }

   public double convertCenterDistanceMul() {
      return this.convertCenterDistanceMul;
   }

   public double convertHeightOffset() {
      return this.convertHeightOffset;
   }

   public double convertVerticalBlend() {
      return this.convertVerticalBlend;
   }

   public double convertJoinWeight() {
      return this.convertJoinWeight;
   }

   public double convertTangentWeight() {
      return this.convertTangentWeight;
   }

   public double convertMotionWeight() {
      return this.convertMotionWeight;
   }

   public double convertBackWeight() {
      return this.convertBackWeight;
   }

   public int minimumConvertTicks() {
      return this.minimumConvertTicks;
   }

   public double convertExitFrontDot() {
      return this.convertExitFrontDot;
   }

   public double convertExitDistanceMul() {
      return this.convertExitDistanceMul;
   }

   public double convertExitClosureAbsMul() {
      return this.convertExitClosureAbsMul;
   }
}
