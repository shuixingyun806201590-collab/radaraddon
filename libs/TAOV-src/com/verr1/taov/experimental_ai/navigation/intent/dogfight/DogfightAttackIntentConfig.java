package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.Air3DTerrainCorrection;

public final class DogfightAttackIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIModule("terrain3dCorrection")
   private final Air3DTerrainCorrection terrain3dCorrection = new Air3DTerrainCorrection();
   @AIParam(
      key = "desiredSpeed",
      description = "Baseline speed commanded while dogfight attack is active.",
      min = 0.0
   )
   private double desiredSpeed = 100.0;
   @AIParam(
      key = "attackHeightOffset",
      description = "Preferred attack height above the current target/anchor altitude before terrain protection further raises it.",
      min = 0.0
   )
   private double attackHeightOffset = 30.0;
   @AIParam(
      key = "clearedHeight",
      description = "Height above ground to be considered as free 3D space.",
      min = 0.0
   )
   private double clearedHeight = 30.0;
   @AIParam(
      key = "minimumAttackAgl",
      description = "Minimum above-ground attack altitude that dogfight attack tries to preserve before terrain correction is applied.",
      min = 0.0
   )
   private double minimumAttackAgl = 30.0;
   @AIParam(
      key = "minimumTrackConfidence",
      description = "Below this track confidence the locked anchor is dropped and attack falls back to snapshot aiming.",
      min = 0.0,
      max = 1.0
   )
   private double minimumTrackConfidence = 0.12;
   @AIParam(
      key = "minimumAnchorConfidence",
      description = "Anchor lock is only kept while predicted track confidence stays above this threshold.",
      min = 0.0,
      max = 1.0
   )
   private double minimumAnchorConfidence = 0.18;
   @AIParam(
      key = "minimumAnchorTime",
      description = "Minimum forward time used when seeding the attack anchor on the predicted target track.",
      min = 0.0
   )
   private double minimumAnchorTime = 0.2;
   @AIParam(
      key = "maximumAnchorTime",
      description = "Maximum forward time used when seeding the attack anchor on the predicted target track.",
      min = 0.05
   )
   private double maximumAnchorTime = 1.8;
   @AIParam(
      key = "anchorSeedTimeScale",
      description = "Multiplier applied to the simple constant-speed intercept time used when seeding the attack anchor, so the first lock can look farther ahead than raw bullet flight time.",
      min = 0.1
   )
   private double anchorSeedTimeScale = 1.6;
   @AIParam(
      key = "anchorProjectionAngleToleranceRad",
      description = "If the locked anchor reprojects onto the updated track with a larger line-of-sight angle change than this threshold, the anchor is reseeded.",
      min = 0.0,
      max = 3.1416
   )
   private double anchorProjectionAngleToleranceRad = 0.52;
   @AIParam(
      key = "anchorStableAngleToleranceRad",
      description = "Anchor line-of-sight drift under this angular threshold is treated as stable and increments lockStableTicks.",
      min = 0.0,
      max = 3.1416
   )
   private double anchorStableAngleToleranceRad = 0.1;
   @AIParam(
      key = "snapshotLookaheadSeconds",
      description = "Fallback lookahead time used when attack temporarily degrades from locked-anchor aiming to snapshot aiming.",
      min = 0.0
   )
   private double snapshotLookaheadSeconds = 3.0;
   @AIParam(
      key = "travelAnchorWeight",
      description = "Weight of the anchor/aim point direction in the base travel vector while a stable anchor is available.",
      min = 0.0
   )
   private double travelAnchorWeight = 0.55;
   @AIParam(
      key = "travelTrackWeight",
      description = "Weight of the predicted target track direction in the base travel vector while a stable anchor is available.",
      min = 0.0
   )
   private double travelTrackWeight = 0.3;
   @AIParam(
      key = "travelMotionWeight",
      description = "Weight of the current self motion direction in the base travel vector while a stable anchor is available.",
      min = 0.0
   )
   private double travelMotionWeight = 0.2;
   @AIParam(
      key = "fallbackTargetWeight",
      description = "Weight of the fallback snapshot aim direction in the base travel vector when no stable anchor is available.",
      min = 0.0
   )
   private double fallbackTargetWeight = 0.7;
   @AIParam(
      key = "fallbackTrackWeight",
      description = "Weight of the predicted target track direction in the fallback travel vector when no stable anchor is available.",
      min = 0.0
   )
   private double fallbackTrackWeight = 0.2;
   @AIParam(
      key = "fallbackMotionWeight",
      description = "Weight of the current self motion direction in the fallback travel vector when no stable anchor is available.",
      min = 0.0
   )
   private double fallbackMotionWeight = 0.25;
   @AIParam(
      key = "aimBlend",
      description = "Blend from the base travel vector toward the active attack aim direction when producing the final nominal aim direction.",
      min = 0.0,
      max = 1.0
   )
   private double aimBlend = 0.82;
   @AIParam(
      key = "sampleBlend",
      description = "Blend from the base travel vector toward the nominal clamped aim direction when producing the final nominal aim direction.",
      min = 0.0,
      max = 1.0
   )
   private double sampleBlend = 0.6;
   @AIParam(
      key = "turnRateScale",
      description = "Optional turn-limiter scale override used while dogfight attack is active. Set below 0 to keep the navigation limiter default.",
      min = -1.0,
      max = 1.0
   )
   private double turnRateScale = 0.7;
   @AIParam(
      key = "maximumAimPitchAboveLosRad",
      description = "Dogfight point-fire solutions are rejected when their upward pitch exceeds the direct line-of-sight pitch by more than this amount, preventing high-arc lofted aim from taking over aircraft attitude.",
      min = 0.0,
      max = 1.57
   )
   private double maximumAimPitchAboveLosRad = 0.24;
   @AIParam(
      key = "fireMissDistance",
      description = "Immediate-shot miss distance required to open a burst latch against the predicted target track.",
      min = 0.0
   )
   private double fireMissDistance = 14.0;
   @AIParam(
      key = "fireHoldMissDistance",
      description = "Immediate-shot miss distance tolerated while an existing burst latch is still being held.",
      min = 0.0
   )
   private double fireHoldMissDistance = 20.0;
   @AIParam(
      key = "snapshotMissDistance",
      description = "Tighter miss distance used for opportunistic snapshot fire when no stable anchor is available.",
      min = 0.0
   )
   private double snapshotMissDistance = 8.0;
   @AIParam(
      key = "fireSlackTolerance",
      description = "Absolute slack window required to open burst fire while a stable anchor is active.",
      min = 0.0
   )
   private double fireSlackTolerance = 0.18;
   @AIParam(
      key = "fireHoldSlackTolerance",
      description = "Absolute slack window tolerated while an existing burst latch is still being held.",
      min = 0.0
   )
   private double fireHoldSlackTolerance = 0.3;
   @AIParam(
      key = "resetSlackThreshold",
      description = "If anchor slack falls below this threshold the current locked anchor is discarded and attack reseeds or snapshots instead.",
      max = 0.0
   )
   private double resetSlackThreshold = -0.35;
   @AIParam(
      key = "burstLatchTicks",
      description = "Number of ticks a valid burst latch may keep requesting weapon release while the immediate-shot window remains open.",
      min = 0.0
   )
   private int burstLatchTicks = 4;
   @AIParam(
      key = "minimumLockStableTicks",
      description = "Stable anchor ticks required before burst fire may open on a locked anchor.",
      min = 0.0
   )
   private int minimumLockStableTicks = 2;

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public Air3DTerrainCorrection terrain3dCorrection() {
      return this.terrain3dCorrection;
   }

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public double attackHeightOffset() {
      return this.attackHeightOffset;
   }

   public double clearedHeight() {
      return this.clearedHeight;
   }

   public double minimumAttackAgl() {
      return this.minimumAttackAgl;
   }

   public double minimumTrackConfidence() {
      return this.minimumTrackConfidence;
   }

   public double minimumAnchorConfidence() {
      return this.minimumAnchorConfidence;
   }

   public double minimumAnchorTime() {
      return this.minimumAnchorTime;
   }

   public double maximumAnchorTime() {
      return this.maximumAnchorTime;
   }

   public double anchorSeedTimeScale() {
      return this.anchorSeedTimeScale;
   }

   public double anchorProjectionAngleToleranceRad() {
      return this.anchorProjectionAngleToleranceRad;
   }

   public double anchorStableAngleToleranceRad() {
      return this.anchorStableAngleToleranceRad;
   }

   public double snapshotLookaheadSeconds() {
      return this.snapshotLookaheadSeconds;
   }

   public double travelAnchorWeight() {
      return this.travelAnchorWeight;
   }

   public double travelTrackWeight() {
      return this.travelTrackWeight;
   }

   public double travelMotionWeight() {
      return this.travelMotionWeight;
   }

   public double fallbackTargetWeight() {
      return this.fallbackTargetWeight;
   }

   public double fallbackTrackWeight() {
      return this.fallbackTrackWeight;
   }

   public double fallbackMotionWeight() {
      return this.fallbackMotionWeight;
   }

   public double aimBlend() {
      return this.aimBlend;
   }

   public double sampleBlend() {
      return this.sampleBlend;
   }

   public double turnRateScale() {
      return this.turnRateScale < 0.0 ? Double.NaN : this.turnRateScale;
   }

   public double maximumAimPitchAboveLosRad() {
      return this.maximumAimPitchAboveLosRad;
   }

   public double fireMissDistance() {
      return this.fireMissDistance;
   }

   public double fireHoldMissDistance() {
      return this.fireHoldMissDistance;
   }

   public double snapshotMissDistance() {
      return this.snapshotMissDistance;
   }

   public double fireSlackTolerance() {
      return this.fireSlackTolerance;
   }

   public double fireHoldSlackTolerance() {
      return this.fireHoldSlackTolerance;
   }

   public double resetSlackThreshold() {
      return this.resetSlackThreshold;
   }

   public int burstLatchTicks() {
      return this.burstLatchTicks;
   }

   public int minimumLockStableTicks() {
      return this.minimumLockStableTicks;
   }

   public AirTrackPredictConfig predictConfig() {
      return AirTrackPredictConfig.defaults();
   }

   public AirTrackProjectionConfig projectionConfig() {
      return AirTrackProjectionConfig.defaults();
   }

   public AirImmediateShotClosestConfig closestConfig() {
      return AirImmediateShotClosestConfig.defaults();
   }
}
