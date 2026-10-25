package com.verr1.taov.experimental_ai.navigation.intent.loiter;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;

public final class FigureEightLoiterIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Speed requested while loitering in a local figure-eight wait pattern.",
      min = 0.0
   )
   private double desiredSpeed = 70.0;
   @AIParam(
      key = "anchorResetDistance",
      description = "Reset the local loiter anchor if the aircraft drifts farther than this distance.",
      min = 1.0
   )
   private double anchorResetDistance = 400.0;
   @AIParam(
      key = "orbitRadius",
      description = "Preferred radius of each half-orbit in the figure-eight loiter pattern.",
      min = 1.0
   )
   private double orbitRadius = 90.0;
   @AIParam(
      key = "switchFarDistance",
      description = "Re-arm the direction switch after the aircraft moves far enough from the anchor.",
      min = 1.0
   )
   private double switchFarDistance = 100.0;
   @AIParam(
      key = "switchNearDistance",
      description = "Flip turn direction when the aircraft cuts back close enough to the anchor.",
      min = 1.0
   )
   private double switchNearDistance = 50.0;
   @AIParam(
      key = "radialGain",
      description = "Strength of the pull back toward the preferred orbit radius.",
      min = 0.0
   )
   private double radialGain = 1.15;
   @AIParam(
      key = "verticalBlend",
      description = "How much of the current nose pitch to keep while loitering.",
      min = 0.0,
      max = 1.0
   )
   private double verticalBlend = 0.2;

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public double anchorResetDistance() {
      return this.anchorResetDistance;
   }

   public double orbitRadius() {
      return this.orbitRadius;
   }

   public double switchFarDistance() {
      return this.switchFarDistance;
   }

   public double switchNearDistance() {
      return this.switchNearDistance;
   }

   public double radialGain() {
      return this.radialGain;
   }

   public double verticalBlend() {
      return this.verticalBlend;
   }
}
