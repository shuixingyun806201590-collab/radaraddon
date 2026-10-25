package com.verr1.taov.experimental_ai.navigation.intent.standoff;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;

public class FlatStandOffIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredStandOffDistance",
      description = "Horizontal distance that flat stand-off flight tries to open from the bound target before reporting success.",
      min = 0.0
   )
   private double desiredStandOffDistance = 480.0;
   @AIParam(
      key = "satisfiedMargin",
      description = "Extra tolerance added around the stand-off distance before the intent reports success.",
      min = 0.0
   )
   private double satisfiedMargin = 20.0;
   @AIParam(
      key = "desiredSpeed",
      description = "Cruise speed requested while opening flat stand-off distance.",
      min = 0.0
   )
   private double desiredSpeed = 66.0;
   @AIParam(
      key = "egressHeightOffset",
      description = "Preferred altitude offset above both target altitude and sampled terrain while flying the leave/egress leg.",
      min = 0.0
   )
   private double egressHeightOffset = 70.0;
   @AIParam(
      key = "awayWeight",
      description = "Selection weight for the pure target-away egress heading.",
      min = 0.0
   )
   private double awayWeight = 1.0;
   @AIParam(
      key = "sideBreakWeight",
      description = "Selection weight for side-breaking egress headings based on the away direction.",
      min = 0.0
   )
   private double sideBreakWeight = 1.1;
   @AIParam(
      key = "forwardWeight",
      description = "Selection weight for the egress heading that stays closest to the current nose direction while still opening distance from the target.",
      min = 0.0
   )
   private double forwardWeight = 2.2;
   @AIParam(
      key = "forwardSideWeight",
      description = "Selection weight for forward-biased side break egress headings.",
      min = 0.0
   )
   private double forwardSideWeight = 1.4;
   @AIParam(
      key = "sideBreakYawRad",
      description = "Yaw offset applied to the away direction for wide break turns during egress, in radians.",
      min = 0.0,
      max = 3.15
   )
   private double sideBreakYawRad = Math.toRadians(55.0);
   @AIParam(
      key = "forwardSideYawRad",
      description = "Yaw offset applied around the forward-biased egress heading for smaller random side breaks, in radians.",
      min = 0.0,
      max = 3.15
   )
   private double forwardSideYawRad = Math.toRadians(28.0);
   @AIParam(
      key = "maxForwardBiasYawRad",
      description = "Maximum yaw deviation from the pure away heading toward the current nose direction when building forward-biased egress candidates, in radians.",
      min = 0.0,
      max = 3.15
   )
   private double maxForwardBiasYawRad = Math.toRadians(70.0);
   @AIParam(
      key = "minimumAwayDot",
      description = "Minimum horizontal dot with the pure away direction that any randomly chosen egress heading must preserve.",
      min = -1.0,
      max = 1.0
   )
   private double minimumAwayDot = 0.2;

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public double desiredStandOffDistance() {
      return this.desiredStandOffDistance;
   }

   public double satisfiedMargin() {
      return this.satisfiedMargin;
   }

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public double egressHeightOffset() {
      return this.egressHeightOffset;
   }

   public double awayWeight() {
      return this.awayWeight;
   }

   public double sideBreakWeight() {
      return this.sideBreakWeight;
   }

   public double forwardWeight() {
      return this.forwardWeight;
   }

   public double forwardSideWeight() {
      return this.forwardSideWeight;
   }

   public double sideBreakYawRad() {
      return this.sideBreakYawRad;
   }

   public double forwardSideYawRad() {
      return this.forwardSideYawRad;
   }

   public double maxForwardBiasYawRad() {
      return this.maxForwardBiasYawRad;
   }

   public double minimumAwayDot() {
      return this.minimumAwayDot;
   }
}
