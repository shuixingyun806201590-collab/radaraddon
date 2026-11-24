package com.verr1.taov.experimental_naval.weapon.aim;

public record NavalTwoStageAimConfig(
   NavalCoarseAimConfig coarse,
   NavalFineAimConfig fine,
   double enterFineAngleRad,
   double fireGateAngleRad,
   int lockConfirmTicks,
   int maxFailureTicks,
   double maxFineSpatialResidual
) {
   public NavalTwoStageAimConfig(
      NavalCoarseAimConfig coarse,
      NavalFineAimConfig fine,
      double enterFineAngleRad,
      double fireGateAngleRad,
      int lockConfirmTicks,
      int maxFailureTicks,
      double maxFineSpatialResidual
   ) {
      coarse = coarse == null ? NavalCoarseAimConfig.standard() : coarse;
      fine = fine == null ? NavalFineAimConfig.standard() : fine;
      enterFineAngleRad = Math.max(0.0, enterFineAngleRad);
      fireGateAngleRad = Math.max(0.0, fireGateAngleRad);
      lockConfirmTicks = Math.max(1, lockConfirmTicks);
      maxFailureTicks = Math.max(1, maxFailureTicks);
      maxFineSpatialResidual = Math.max(0.0, maxFineSpatialResidual);
      this.coarse = coarse;
      this.fine = fine;
      this.enterFineAngleRad = enterFineAngleRad;
      this.fireGateAngleRad = fireGateAngleRad;
      this.lockConfirmTicks = lockConfirmTicks;
      this.maxFailureTicks = maxFailureTicks;
      this.maxFineSpatialResidual = maxFineSpatialResidual;
   }

   public static NavalTwoStageAimConfig standard() {
      return new NavalTwoStageAimConfig(NavalCoarseAimConfig.standard(), NavalFineAimConfig.standard(), Math.toRadians(6.0), Math.toRadians(1.5), 2, 8, 1.5);
   }
}
