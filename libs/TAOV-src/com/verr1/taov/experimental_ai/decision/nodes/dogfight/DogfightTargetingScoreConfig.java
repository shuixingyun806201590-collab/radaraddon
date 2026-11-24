package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class DogfightTargetingScoreConfig {
   @AIParam(
      key = "targetFrontWeight",
      description = "Bonus added to attack-target scoring when a candidate already fits dogfight front-attack geometry.",
      min = 0.0
   )
   private double targetFrontWeight = 4.5;
   @AIParam(
      key = "targetRangeWeight",
      description = "Bonus added to attack-target scoring when a candidate is already outside the minimum dogfight attack range gate.",
      min = 0.0
   )
   private double targetRangeWeight = 2.0;
   @AIParam(
      key = "targetTooClosePenalty",
      description = "Penalty added to attack-target scoring when a candidate is too close for the dogfight attack gate.",
      min = 0.0
   )
   private double targetTooClosePenalty = 4.5;
   @AIParam(
      key = "targetPassedPenalty",
      description = "Penalty added to attack-target scoring when a candidate is already in passed/overshot rear geometry.",
      min = 0.0
   )
   private double targetPassedPenalty = 5.5;
   @AIParam(
      key = "targetRearBlockPenalty",
      description = "Penalty added to attack-target scoring when a candidate is strongly rear-blocking the nose line.",
      min = 0.0
   )
   private double targetRearBlockPenalty = 7.5;
   @AIParam(
      key = "targetMemoryWeight",
      description = "Short-lived memory bonus used to keep the previous dogfight attack target preferred across refreshes.",
      min = 0.0
   )
   private double targetMemoryWeight = 3.0;
   @AIParam(
      key = "targetMemoryTicks",
      description = "Lifetime in ticks of the dogfight attack-target memory bonus.",
      min = 0.0
   )
   private int targetMemoryTicks = 24;
   @AIParam(
      key = "threatSpeedWeight",
      description = "Bonus added to dogfight threat scoring when a candidate is moving fast.",
      min = 0.0
   )
   private double threatSpeedWeight = 6.0;
   @AIParam(
      key = "threatSpeedFloorMul",
      description = "Target speed multiple of ideal speed where dogfight threat speed bonus starts.",
      min = 0.0
   )
   private double threatSpeedFloorMul = 0.35;
   @AIParam(
      key = "threatSpeedFullMul",
      description = "Target speed multiple of ideal speed where dogfight threat speed bonus is full.",
      min = 0.01
   )
   private double threatSpeedFullMul = 1.25;
   @AIParam(
      key = "threatRearWeight",
      description = "Bonus added to dogfight threat scoring when a candidate is inside the wide rear cone.",
      min = 0.0
   )
   private double threatRearWeight = 4.5;
   @AIParam(
      key = "threatRearConeDeg",
      description = "Wide rear cone half-angle used by dogfight threat scoring.",
      min = 1.0,
      max = 179.0
   )
   private double threatRearConeDeg = 70.0;
   @AIParam(
      key = "threatLowLosWeight",
      description = "Bonus added to dogfight threat scoring when a candidate produces low body-frame LOS motion.",
      min = 0.0
   )
   private double threatLowLosWeight = 3.0;
   @AIParam(
      key = "threatClosingWeight",
      description = "Bonus added to threat scoring when a candidate is closing along the rear aspect.",
      min = 0.0
   )
   private double threatClosingWeight = 1.5;
   @AIParam(
      key = "threatStickinessWeight",
      description = "Bonus added to keep the currently selected dogfight threat preferred during reselection.",
      min = 0.0
   )
   private double threatStickinessWeight = 2.0;

   public double targetFrontWeight() {
      return this.targetFrontWeight;
   }

   public double targetRangeWeight() {
      return this.targetRangeWeight;
   }

   public double targetTooClosePenalty() {
      return this.targetTooClosePenalty;
   }

   public double targetPassedPenalty() {
      return this.targetPassedPenalty;
   }

   public double targetRearBlockPenalty() {
      return this.targetRearBlockPenalty;
   }

   public double targetMemoryWeight() {
      return this.targetMemoryWeight;
   }

   public int targetMemoryTicks() {
      return Math.max(0, this.targetMemoryTicks);
   }

   public double threatSpeedWeight() {
      return this.threatSpeedWeight;
   }

   public double threatSpeedFloorMul() {
      return Math.max(0.0, this.threatSpeedFloorMul);
   }

   public double threatSpeedFullMul() {
      return Math.max(0.01, this.threatSpeedFullMul);
   }

   public double threatRearWeight() {
      return this.threatRearWeight;
   }

   public double threatRearConeDeg() {
      return Math.max(1.0, Math.min(179.0, this.threatRearConeDeg));
   }

   public double threatLowLosWeight() {
      return this.threatLowLosWeight;
   }

   public double threatClosingWeight() {
      return this.threatClosingWeight;
   }

   public double threatStickinessWeight() {
      return this.threatStickinessWeight;
   }
}
