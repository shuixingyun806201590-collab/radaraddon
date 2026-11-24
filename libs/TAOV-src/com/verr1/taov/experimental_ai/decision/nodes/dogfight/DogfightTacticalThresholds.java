package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.util.VecMath;

public record DogfightTacticalThresholds(
   double attackFrontDotEnter,
   double attackFrontDotExit,
   double defenseRearDotEnter,
   double defenseRearDotExit,
   double defenseHardRearDot,
   double defenseNoseDotEnter,
   double defenseNoseDotExit,
   double attackPassedRearDot,
   double attackRearBlockDot,
   double attackRangeDistance,
   double defenseHardDistance,
   double defenseCloseDistance,
   double defenseLowLosEnter,
   double defenseLowLosExit,
   double defenseClosingEnter,
   double defenseClosingExit
) {
   public static DogfightTacticalThresholds from(DogfightTacticalScale scale, DogfightTransitionConfig config) {
      double omega = scale.referenceTurnRate();
      double turnRadius = scale.turnRadius();
      return new DogfightTacticalThresholds(
         dotThreshold(omega, config.attackEnterLookTime(), config.attackEnterMinDeg(), config.attackEnterMaxDeg()),
         dotThreshold(omega, config.attackExitLookTime(), config.attackExitMinDeg(), config.attackExitMaxDeg()),
         dotThreshold(omega, config.defenseRearEnterLookTime(), config.defenseRearEnterMinDeg(), config.defenseRearEnterMaxDeg()),
         dotThreshold(omega, config.defenseRearExitLookTime(), config.defenseRearExitMinDeg(), config.defenseRearExitMaxDeg()),
         dotThreshold(omega, config.defenseHardRearLookTime(), config.defenseHardRearMinDeg(), config.defenseHardRearMaxDeg()),
         dotThreshold(omega, config.defenseNoseEnterLookTime(), config.defenseNoseEnterMinDeg(), config.defenseNoseEnterMaxDeg()),
         dotThreshold(omega, config.defenseNoseExitLookTime(), config.defenseNoseExitMinDeg(), config.defenseNoseExitMaxDeg()),
         dotThreshold(omega, config.attackPassedRearLookTime(), config.attackPassedRearMinDeg(), config.attackPassedRearMaxDeg()),
         dotThreshold(omega, config.attackRearBlockLookTime(), config.attackRearBlockMinDeg(), config.attackRearBlockMaxDeg()),
         config.attackRangeRadiusMul() * turnRadius,
         config.defenseHardRadiusMul() * turnRadius,
         config.defenseCloseRadiusMul() * turnRadius,
         config.defenseLowLosEnterMul() * omega,
         config.defenseLowLosExitMul() * omega,
         config.defenseClosingEnterMul() * scale.idealSpeed(),
         config.defenseClosingExitMul() * scale.idealSpeed()
      );
   }

   private static double dotThreshold(double omega, double lookTime, double minDeg, double maxDeg) {
      double angle = VecMath.clamp(omega * Math.max(0.05, lookTime), Math.toRadians(minDeg), Math.toRadians(maxDeg));
      return Math.cos(angle);
   }
}
