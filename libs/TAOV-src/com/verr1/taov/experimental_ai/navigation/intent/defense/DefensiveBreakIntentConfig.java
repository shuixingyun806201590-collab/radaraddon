package com.verr1.taov.experimental_ai.navigation.intent.defense;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;

public final class DefensiveBreakIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Baseline speed used by defensive displacement.",
      min = 0.0
   )
   private double desiredSpeed = 100.0;
   @AIParam(
      key = "biteDistance",
      description = "Maximum distance at which a rear attacker is treated as actively biting.",
      min = 0.0
   )
   private double biteDistance = 360.0;
   @AIParam(
      key = "biteRearDot",
      description = "Required rear-sector dot. A larger value demands the threat be deeper behind the aircraft.",
      min = 0.0,
      max = 1.0
   )
   private double biteRearDot = 0.25;
   @AIParam(
      key = "biteIntentDot",
      description = "Required dot between threat motion and direction to self.",
      min = -1.0,
      max = 1.0
   )
   private double biteIntentDot = 0.15;
   @AIParam(
      key = "minimumClosingRate",
      description = "Minimum relative closing rate for an active bite. Negative values allow co-speed tail holds.",
      min = -100.0
   )
   private double minimumClosingRate = -30.0;
   @AIParam(
      key = "preferredAgl",
      description = "Preferred defensive altitude above sampled terrain or surface.",
      min = 0.0
   )
   private double preferredAgl = 44.0;
   @AIParam(
      key = "terrainClearance",
      description = "Defensive clearance above the highest sampled terrain point.",
      min = 0.0
   )
   private double terrainClearance = 18.0;
   @AIParam(
      key = "displaceSafetyMargin",
      description = "Extra safety altitude kept during wave displacement.",
      min = 0.0
   )
   private double displaceSafetyMargin = 12.0;
   @AIParam(
      key = "waveAmplitude",
      description = "Altitude wave amplitude used during displacement.",
      min = 0.0
   )
   private double waveAmplitude = 80.0;
   @AIParam(
      key = "wavePeriodTicks",
      description = "Wave period in game ticks.",
      min = 1.0
   )
   private double wavePeriodTicks = 60.0;
   @AIParam(
      key = "terrainPressureSlope",
      description = "Terrain climb slope above which downward wave movement is suppressed.",
      min = 0.0
   )
   private double terrainPressureSlope = 0.35;
   @AIParam(
      key = "terrainPressureWaveScale",
      description = "Wave amplitude multiplier while terrain pressure is active.",
      min = 0.0,
      max = 1.0
   )
   private double terrainPressureWaveScale = 0.25;
   @AIParam(
      key = "vMinRearRatio",
      description = "Minimum-speed ratio while the threat remains deep in the six o'clock position.",
      min = 0.0,
      max = 1.0
   )
   private double vMinRearRatio = 0.95;
   @AIParam(
      key = "vMinBeamRatio",
      description = "Minimum-speed ratio while the threat approaches the 3/9 line.",
      min = 0.0,
      max = 1.0
   )
   private double vMinBeamRatio = 0.7;
   @AIParam(
      key = "turnRateAccelRear",
      description = "Turn-rate scale used while accelerating with the threat near six o'clock.",
      min = 0.0,
      max = 2.0
   )
   private double turnRateAccelRear = 0.78;
   @AIParam(
      key = "turnRateAccelBeam",
      description = "Turn-rate scale used while accelerating with the threat near the beam.",
      min = 0.0,
      max = 2.0
   )
   private double turnRateAccelBeam = 0.6;
   @AIParam(
      key = "turnRateBrakeRear",
      description = "Turn-rate scale used while braking with the threat near six o'clock.",
      min = 0.0,
      max = 2.0
   )
   private double turnRateBrakeRear = 0.86;
   @AIParam(
      key = "turnRateBrakeBeam",
      description = "Turn-rate scale used while braking with the threat near the beam.",
      min = 0.0,
      max = 2.0
   )
   private double turnRateBrakeBeam = 1.18;
   @AIParam(
      key = "brakeEnterBandFraction",
      description = "Fraction of the current [vMin, vMax] band above which braking begins.",
      min = 0.0,
      max = 1.0
   )
   private double brakeEnterBandFraction = 0.12;
   @AIParam(
      key = "brakeExitBandFraction",
      description = "Fraction of the current [vMin, vMax] band below which braking ends.",
      min = 0.0,
      max = 1.0
   )
   private double brakeExitBandFraction = 0.12;

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public double biteDistance() {
      return this.biteDistance;
   }

   public double biteRearDot() {
      return this.biteRearDot;
   }

   public double biteIntentDot() {
      return this.biteIntentDot;
   }

   public double minimumClosingRate() {
      return this.minimumClosingRate;
   }

   public double preferredAgl() {
      return this.preferredAgl;
   }

   public double terrainClearance() {
      return this.terrainClearance;
   }

   public double displaceSafetyMargin() {
      return this.displaceSafetyMargin;
   }

   public double waveAmplitude() {
      return this.waveAmplitude;
   }

   public double wavePeriodTicks() {
      return this.wavePeriodTicks;
   }

   public double terrainPressureSlope() {
      return this.terrainPressureSlope;
   }

   public double terrainPressureWaveScale() {
      return this.terrainPressureWaveScale;
   }

   public double vMinRearRatio() {
      return this.vMinRearRatio;
   }

   public double vMinBeamRatio() {
      return this.vMinBeamRatio;
   }

   public double turnRateAccelRear() {
      return this.turnRateAccelRear;
   }

   public double turnRateAccelBeam() {
      return this.turnRateAccelBeam;
   }

   public double turnRateBrakeRear() {
      return this.turnRateBrakeRear;
   }

   public double turnRateBrakeBeam() {
      return this.turnRateBrakeBeam;
   }

   public double brakeEnterBandFraction() {
      return this.brakeEnterBandFraction;
   }

   public double brakeExitBandFraction() {
      return this.brakeExitBandFraction;
   }
}
