package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class AirPassabilityProfile {
   @AIParam(
      key = "enabled",
      description = "Enable multi-tick forward passability checks that can escalate intents into local breakout."
   )
   private boolean enabled = true;
   @AIParam(
      key = "scanHalfAngleRad",
      description = "Half-angle of the horizontal breakout scan used when evaluating nearby escape corridors.",
      min = 0.0,
      max = 3.15
   )
   private double scanHalfAngleRad = Math.PI * 3.0 / 4.0;
   @AIParam(
      key = "scanRayCount",
      description = "How many horizontal candidate directions are evaluated when checking corridor passability.",
      min = 1.0
   )
   private int scanRayCount = 7;
   @AIParam(
      key = "minimumOpenDistance",
      description = "Minimum ahead distance that should stay clear before a direction counts as comfortably open.",
      min = 1.0
   )
   private double minimumOpenDistance = 48.0;
   @AIParam(
      key = "obstaclePressureDistance",
      description = "Obstacle distance under which a direction is considered pressured for breakout scoring.",
      min = 1.0
   )
   private double obstaclePressureDistance = 96.0;
   @AIParam(
      key = "obstacleBlockedDistance",
      description = "Obstacle distance under which the front direction is treated as blocked for breakout decisions.",
      min = 1.0
   )
   private double obstacleBlockedDistance = 32.0;
   @AIParam(
      key = "terrainPressureFractionThreshold",
      description = "Terrain sample fraction above the current height that starts counting as corridor pressure.",
      min = 0.0,
      max = 1.0
   )
   private double terrainPressureFractionThreshold = 0.22;
   @AIParam(
      key = "terrainWallFractionThreshold",
      description = "Terrain sample fraction above the current height that counts as a wall when climb demand is also too high.",
      min = 0.0,
      max = 1.0
   )
   private double terrainWallFractionThreshold = 0.55;
   @AIParam(
      key = "maxClimbSlope",
      description = "Maximum climb slope passability assumes the aircraft can sustain before terrain is treated as a wall.",
      min = 0.0,
      max = 1.0
   )
   private double maxClimbSlope = 0.42;
   @AIParam(
      key = "forwardBiasWeight",
      description = "Penalty weight applied to large yaw offsets when ranking breakout candidates.",
      min = 0.0
   )
   private double forwardBiasWeight = 18.0;
   @AIParam(
      key = "terrainPenaltyWeight",
      description = "Penalty weight applied to terrain climb demand and terrain wall fraction during breakout scoring.",
      min = 0.0
   )
   private double terrainPenaltyWeight = 36.0;
   @AIParam(
      key = "breakRecommendTicks",
      description = "How many pressured ticks are needed before passability escalates to breakout recommendation.",
      min = 1.0
   )
   private int breakRecommendTicks = 8;
   @AIParam(
      key = "breakRequiredTicks",
      description = "How many fully blocked ticks are needed before passability escalates to breakout required.",
      min = 1.0
   )
   private int breakRequiredTicks = 14;
   @AIParam(
      key = "recoverOpenTicks",
      description = "How many consecutive open ticks are needed before breakout is considered recovered.",
      min = 1.0
   )
   private int recoverOpenTicks = 10;

   public boolean enabled() {
      return this.enabled;
   }

   public double scanHalfAngleRad() {
      return this.scanHalfAngleRad;
   }

   public int scanRayCount() {
      return this.scanRayCount;
   }

   public double minimumOpenDistance() {
      return this.minimumOpenDistance;
   }

   public double obstaclePressureDistance() {
      return this.obstaclePressureDistance;
   }

   public double obstacleBlockedDistance() {
      return this.obstacleBlockedDistance;
   }

   public double terrainPressureFractionThreshold() {
      return this.terrainPressureFractionThreshold;
   }

   public double terrainWallFractionThreshold() {
      return this.terrainWallFractionThreshold;
   }

   public double maxClimbSlope() {
      return this.maxClimbSlope;
   }

   public double forwardBiasWeight() {
      return this.forwardBiasWeight;
   }

   public double terrainPenaltyWeight() {
      return this.terrainPenaltyWeight;
   }

   public int breakRecommendTicks() {
      return this.breakRecommendTicks;
   }

   public int breakRequiredTicks() {
      return this.breakRequiredTicks;
   }

   public int recoverOpenTicks() {
      return this.recoverOpenTicks;
   }
}
