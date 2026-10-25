package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class DogfightTransitionConfig {
   @AIParam(
      key = "windowTicks",
      description = "Observation window in game ticks used by dogfight tactical state switching.",
      min = 4.0
   )
   private int windowTicks = 18;
   @AIParam(
      key = "omegaBlend",
      description = "Blend factor from nominal turn rate toward current speed-adjusted turn rate.",
      min = 0.0,
      max = 1.0
   )
   private double omegaBlend = 0.35;
   @AIParam(
      key = "omegaFloorRatio",
      description = "Lower bound ratio applied to nominal turn rate when deriving tactical thresholds.",
      min = 0.1,
      max = 1.0
   )
   private double omegaFloorRatio = 0.55;
   @AIParam(
      key = "attackEnterLookTime",
      description = "Time horizon converted into the attack-enter front-sector dot threshold.",
      min = 0.05
   )
   private double attackEnterLookTime = 0.95;
   @AIParam(
      key = "attackEnterMinDeg",
      description = "Minimum front-sector angle used for attack-enter threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double attackEnterMinDeg = 20.0;
   @AIParam(
      key = "attackEnterMaxDeg",
      description = "Maximum front-sector angle used for attack-enter threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double attackEnterMaxDeg = 100.0;
   @AIParam(
      key = "attackExitLookTime",
      description = "Time horizon converted into the attack-hold front-sector dot threshold.",
      min = 0.05
   )
   private double attackExitLookTime = 1.25;
   @AIParam(
      key = "attackExitMinDeg",
      description = "Minimum front-sector angle used for attack-hold threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double attackExitMinDeg = 25.0;
   @AIParam(
      key = "attackExitMaxDeg",
      description = "Maximum front-sector angle used for attack-hold threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double attackExitMaxDeg = 120.0;
   @AIParam(
      key = "defenseRearEnterLookTime",
      description = "Time horizon converted into the defense-enter rear-sector threshold.",
      min = 0.05
   )
   private double defenseRearEnterLookTime = 0.85;
   @AIParam(
      key = "defenseRearEnterMinDeg",
      description = "Minimum rear-sector angle used for defense-enter threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseRearEnterMinDeg = 60.0;
   @AIParam(
      key = "defenseRearEnterMaxDeg",
      description = "Maximum rear-sector angle used for defense-enter threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseRearEnterMaxDeg = 90.0;
   @AIParam(
      key = "defenseRearExitLookTime",
      description = "Time horizon converted into the defense-hold rear-sector threshold.",
      min = 0.05
   )
   private double defenseRearExitLookTime = 1.0;
   @AIParam(
      key = "defenseRearExitMinDeg",
      description = "Minimum rear-sector angle used for defense-hold threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseRearExitMinDeg = 75.0;
   @AIParam(
      key = "defenseRearExitMaxDeg",
      description = "Maximum rear-sector angle used for defense-hold threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseRearExitMaxDeg = 105.0;
   @AIParam(
      key = "defenseHardRearLookTime",
      description = "Time horizon used by the hard rear-threat trigger.",
      min = 0.05
   )
   private double defenseHardRearLookTime = 0.55;
   @AIParam(
      key = "defenseHardRearMinDeg",
      description = "Minimum rear-sector angle used by the hard rear-threat trigger.",
      min = 1.0,
      max = 179.0
   )
   private double defenseHardRearMinDeg = 24.0;
   @AIParam(
      key = "defenseHardRearMaxDeg",
      description = "Maximum rear-sector angle used by the hard rear-threat trigger.",
      min = 1.0,
      max = 179.0
   )
   private double defenseHardRearMaxDeg = 95.0;
   @AIParam(
      key = "defenseNoseEnterLookTime",
      description = "Time horizon converted into the threat nose-on enter threshold.",
      min = 0.05
   )
   private double defenseNoseEnterLookTime = 0.7;
   @AIParam(
      key = "defenseNoseEnterMinDeg",
      description = "Minimum angle used for threat nose-on enter threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseNoseEnterMinDeg = 30.0;
   @AIParam(
      key = "defenseNoseEnterMaxDeg",
      description = "Maximum angle used for threat nose-on enter threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseNoseEnterMaxDeg = 105.0;
   @AIParam(
      key = "defenseNoseExitLookTime",
      description = "Time horizon converted into the threat nose-on hold threshold.",
      min = 0.05
   )
   private double defenseNoseExitLookTime = 0.95;
   @AIParam(
      key = "defenseNoseExitMinDeg",
      description = "Minimum angle used for threat nose-on hold threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseNoseExitMinDeg = 42.0;
   @AIParam(
      key = "defenseNoseExitMaxDeg",
      description = "Maximum angle used for threat nose-on hold threshold derivation.",
      min = 1.0,
      max = 179.0
   )
   private double defenseNoseExitMaxDeg = 130.0;
   @AIParam(
      key = "attackPassedRearLookTime",
      description = "Time horizon converted into the overshoot/passed-rear threshold.",
      min = 0.05
   )
   private double attackPassedRearLookTime = 0.55;
   @AIParam(
      key = "attackPassedRearMinDeg",
      description = "Minimum rear angle used by the overshoot/passed-rear threshold.",
      min = 1.0,
      max = 179.0
   )
   private double attackPassedRearMinDeg = 18.0;
   @AIParam(
      key = "attackPassedRearMaxDeg",
      description = "Maximum rear angle used by the overshoot/passed-rear threshold.",
      min = 1.0,
      max = 179.0
   )
   private double attackPassedRearMaxDeg = 90.0;
   @AIParam(
      key = "attackRearBlockLookTime",
      description = "Time horizon converted into the current rear-block threshold that vetoes attack geometry.",
      min = 0.05
   )
   private double attackRearBlockLookTime = 0.35;
   @AIParam(
      key = "attackRearBlockMinDeg",
      description = "Minimum rear angle used by the current rear-block threshold.",
      min = 1.0,
      max = 179.0
   )
   private double attackRearBlockMinDeg = 10.0;
   @AIParam(
      key = "attackRearBlockMaxDeg",
      description = "Maximum rear angle used by the current rear-block threshold.",
      min = 1.0,
      max = 179.0
   )
   private double attackRearBlockMaxDeg = 70.0;
   @AIParam(
      key = "defenseHardRadiusMul",
      description = "Hard rear-threat distance expressed in turn-radius units.",
      min = 0.1
   )
   private double defenseHardRadiusMul = 1.2;
   @AIParam(
      key = "defenseCloseRadiusMul",
      description = "Rear-threat close distance expressed in turn-radius units.",
      min = 0.1
   )
   private double defenseCloseRadiusMul = 3.0;
   @AIParam(
      key = "attackRangeRadiusMul",
      description = "Minimum distance required for attack, expressed in turn-radius units.",
      min = 0.1
   )
   private double attackRangeRadiusMul = 0.7;
   @AIParam(
      key = "defenseLowLosEnterMul",
      description = "Defense-enter low LOS rate expressed as a multiple of the reference turn rate.",
      min = 0.05
   )
   private double defenseLowLosEnterMul = 0.5;
   @AIParam(
      key = "defenseLowLosExitMul",
      description = "Defense-hold low LOS rate expressed as a multiple of the reference turn rate.",
      min = 0.05
   )
   private double defenseLowLosExitMul = 0.7;
   @AIParam(
      key = "defenseClosingEnterMul",
      description = "Defense-enter closing-speed threshold expressed as a multiple of ideal speed.",
      min = 0.0
   )
   private double defenseClosingEnterMul = 0.06;
   @AIParam(
      key = "defenseClosingExitMul",
      description = "Defense-hold closing-speed threshold expressed as a multiple of ideal speed.",
      min = 0.0
   )
   private double defenseClosingExitMul = 0.03;
   @AIParam(
      key = "attackFrontEnterFrac",
      description = "Minimum fraction of the observation window spent in the attack-enter front sector.",
      min = 0.0,
      max = 1.0
   )
   private double attackFrontEnterFrac = 0.55;
   @AIParam(
      key = "attackFrontExitFrac",
      description = "Minimum fraction of the observation window spent in the attack-hold front sector.",
      min = 0.0,
      max = 1.0
   )
   private double attackFrontExitFrac = 0.35;
   @AIParam(
      key = "attackRangeEnterFrac",
      description = "Minimum fraction of the observation window spent outside the attack minimum-distance threshold for attack-enter.",
      min = 0.0,
      max = 1.0
   )
   private double attackRangeEnterFrac = 0.55;
   @AIParam(
      key = "attackRangeExitFrac",
      description = "Minimum fraction of the observation window spent outside the attack minimum-distance threshold for attack-hold.",
      min = 0.0,
      max = 1.0
   )
   private double attackRangeExitFrac = 0.35;
   @AIParam(
      key = "attackPassedMaxEnterFrac",
      description = "Maximum fraction of the observation window allowed in passed/overshot geometry for attack-enter.",
      min = 0.0,
      max = 1.0
   )
   private double attackPassedMaxEnterFrac = 0.3;
   @AIParam(
      key = "attackPassedMaxExitFrac",
      description = "Maximum fraction of the observation window allowed in passed/overshot geometry for attack-hold.",
      min = 0.0,
      max = 1.0
   )
   private double attackPassedMaxExitFrac = 0.55;
   @AIParam(
      key = "defenseRearEnterFrac",
      description = "Minimum fraction of the observation window spent in the rear sector for defense-enter.",
      min = 0.0,
      max = 1.0
   )
   private double defenseRearEnterFrac = 0.2;
   @AIParam(
      key = "defenseRearExitFrac",
      description = "Minimum fraction of the observation window spent in the rear sector for defense-hold.",
      min = 0.0,
      max = 1.0
   )
   private double defenseRearExitFrac = 0.2;
   @AIParam(
      key = "defenseCloseEnterFrac",
      description = "Minimum fraction of the observation window spent inside close rear-threat distance for defense-enter.",
      min = 0.0,
      max = 1.0
   )
   private double defenseCloseEnterFrac = 0.2;
   @AIParam(
      key = "defenseCloseExitFrac",
      description = "Minimum fraction of the observation window spent inside close rear-threat distance for defense-hold.",
      min = 0.0,
      max = 1.0
   )
   private double defenseCloseExitFrac = 0.12;
   @AIParam(
      key = "defenseClosingEnterFrac",
      description = "Minimum fraction of the observation window with strong closure for defense-enter.",
      min = 0.0,
      max = 1.0
   )
   private double defenseClosingEnterFrac = 0.2;
   @AIParam(
      key = "defenseClosingExitFrac",
      description = "Minimum fraction of the observation window with closure for defense-hold.",
      min = 0.0,
      max = 1.0
   )
   private double defenseClosingExitFrac = 0.12;
   @AIParam(
      key = "defenseLowLosEnterFrac",
      description = "Minimum fraction of the observation window with low LOS rate for defense-enter.",
      min = 0.0,
      max = 1.0
   )
   private double defenseLowLosEnterFrac = 0.2;
   @AIParam(
      key = "defenseLowLosExitFrac",
      description = "Minimum fraction of the observation window with low LOS rate for defense-hold.",
      min = 0.0,
      max = 1.0
   )
   private double defenseLowLosExitFrac = 0.12;
   @AIParam(
      key = "defenseNoseEnterFrac",
      description = "Minimum fraction of the observation window with threat motion directed toward self for defense-enter.",
      min = 0.0,
      max = 1.0
   )
   private double defenseNoseEnterFrac = 0.2;
   @AIParam(
      key = "defenseNoseExitFrac",
      description = "Minimum fraction of the observation window with threat motion directed toward self for defense-hold.",
      min = 0.0,
      max = 1.0
   )
   private double defenseNoseExitFrac = 0.12;

   public int windowTicks() {
      return this.windowTicks;
   }

   public double omegaBlend() {
      return this.omegaBlend;
   }

   public double omegaFloorRatio() {
      return this.omegaFloorRatio;
   }

   public double attackEnterLookTime() {
      return this.attackEnterLookTime;
   }

   public double attackEnterMinDeg() {
      return this.attackEnterMinDeg;
   }

   public double attackEnterMaxDeg() {
      return this.attackEnterMaxDeg;
   }

   public double attackExitLookTime() {
      return this.attackExitLookTime;
   }

   public double attackExitMinDeg() {
      return this.attackExitMinDeg;
   }

   public double attackExitMaxDeg() {
      return this.attackExitMaxDeg;
   }

   public double defenseRearEnterLookTime() {
      return this.defenseRearEnterLookTime;
   }

   public double defenseRearEnterMinDeg() {
      return this.defenseRearEnterMinDeg;
   }

   public double defenseRearEnterMaxDeg() {
      return this.defenseRearEnterMaxDeg;
   }

   public double defenseRearExitLookTime() {
      return this.defenseRearExitLookTime;
   }

   public double defenseRearExitMinDeg() {
      return this.defenseRearExitMinDeg;
   }

   public double defenseRearExitMaxDeg() {
      return this.defenseRearExitMaxDeg;
   }

   public double defenseHardRearLookTime() {
      return this.defenseHardRearLookTime;
   }

   public double defenseHardRearMinDeg() {
      return this.defenseHardRearMinDeg;
   }

   public double defenseHardRearMaxDeg() {
      return this.defenseHardRearMaxDeg;
   }

   public double defenseNoseEnterLookTime() {
      return this.defenseNoseEnterLookTime;
   }

   public double defenseNoseEnterMinDeg() {
      return this.defenseNoseEnterMinDeg;
   }

   public double defenseNoseEnterMaxDeg() {
      return this.defenseNoseEnterMaxDeg;
   }

   public double defenseNoseExitLookTime() {
      return this.defenseNoseExitLookTime;
   }

   public double defenseNoseExitMinDeg() {
      return this.defenseNoseExitMinDeg;
   }

   public double defenseNoseExitMaxDeg() {
      return this.defenseNoseExitMaxDeg;
   }

   public double attackPassedRearLookTime() {
      return this.attackPassedRearLookTime;
   }

   public double attackPassedRearMinDeg() {
      return this.attackPassedRearMinDeg;
   }

   public double attackPassedRearMaxDeg() {
      return this.attackPassedRearMaxDeg;
   }

   public double attackRearBlockLookTime() {
      return this.attackRearBlockLookTime;
   }

   public double attackRearBlockMinDeg() {
      return this.attackRearBlockMinDeg;
   }

   public double attackRearBlockMaxDeg() {
      return this.attackRearBlockMaxDeg;
   }

   public double defenseHardRadiusMul() {
      return this.defenseHardRadiusMul;
   }

   public double defenseCloseRadiusMul() {
      return this.defenseCloseRadiusMul;
   }

   public double attackRangeRadiusMul() {
      return this.attackRangeRadiusMul;
   }

   public double defenseLowLosEnterMul() {
      return this.defenseLowLosEnterMul;
   }

   public double defenseLowLosExitMul() {
      return this.defenseLowLosExitMul;
   }

   public double defenseClosingEnterMul() {
      return this.defenseClosingEnterMul;
   }

   public double defenseClosingExitMul() {
      return this.defenseClosingExitMul;
   }

   public double attackFrontEnterFrac() {
      return this.attackFrontEnterFrac;
   }

   public double attackFrontExitFrac() {
      return this.attackFrontExitFrac;
   }

   public double attackRangeEnterFrac() {
      return this.attackRangeEnterFrac;
   }

   public double attackRangeExitFrac() {
      return this.attackRangeExitFrac;
   }

   public double attackPassedMaxEnterFrac() {
      return this.attackPassedMaxEnterFrac;
   }

   public double attackPassedMaxExitFrac() {
      return this.attackPassedMaxExitFrac;
   }

   public double defenseRearEnterFrac() {
      return this.defenseRearEnterFrac;
   }

   public double defenseRearExitFrac() {
      return this.defenseRearExitFrac;
   }

   public double defenseCloseEnterFrac() {
      return this.defenseCloseEnterFrac;
   }

   public double defenseCloseExitFrac() {
      return this.defenseCloseExitFrac;
   }

   public double defenseClosingEnterFrac() {
      return this.defenseClosingEnterFrac;
   }

   public double defenseClosingExitFrac() {
      return this.defenseClosingExitFrac;
   }

   public double defenseLowLosEnterFrac() {
      return this.defenseLowLosEnterFrac;
   }

   public double defenseLowLosExitFrac() {
      return this.defenseLowLosExitFrac;
   }

   public double defenseNoseEnterFrac() {
      return this.defenseNoseEnterFrac;
   }

   public double defenseNoseExitFrac() {
      return this.defenseNoseExitFrac;
   }
}
