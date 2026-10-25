package com.verr1.taov.blocks.player_helm;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovMinecraftUtils;

public class PlayerHelmControlContext {
   public static final double MAX_ROLL_AMPLITUDE = 20.0;
   public static final double MIN_ROLL_PERIOD = 4.0;
   public double lerpedThrust = 0.0;
   public double lerpedPivot = 0.0;
   public volatile double rollAmplitude = 0.0;
   public double lerpedRollAmplitude = 0.0;
   public double rollPhase = 0.0;
   public double rollAngle = 0.0;

   public void update(
      double accelRateFwd,
      double thrust,
      double maxAccelFwd,
      double accelRatePvt,
      double pivot,
      double maxAccelPvt,
      double ts,
      double maxPivotCtx,
      double maxThrustCtx
   ) {
      this.lerpedPivot = this.lerpedPivot + MathUtils.clamp(accelRatePvt * (pivot - this.lerpedPivot), maxAccelPvt) * ts;
      double maxThrustPenalty = Math.max(1.0 - 0.5 * Math.abs(this.lerpedPivot) / (maxPivotCtx + 0.01), 0.0);
      this.lerpedThrust = this.lerpedThrust
         + MathUtils.clamp(
               accelRateFwd * (thrust * maxThrustPenalty - this.lerpedThrust), maxAccelFwd * (1.0 - 0.5 * Math.abs(this.lerpedThrust) / (maxThrustCtx + 1.0))
            )
            * ts;
      double actualMaxPivot = maxPivotCtx * (1.0 - 0.75 * Math.min(this.lerpedThrust / maxThrustCtx, 1.0));
      this.lerpedPivot = TaovMathUtils.saturateDouble(this.lerpedPivot, actualMaxPivot, -actualMaxPivot);
   }

   public void updateRoll(double ts, double period, double ampLerpRate) {
      double target = TaovMathUtils.saturateDoublePositive(this.rollAmplitude, 20.0);
      this.lerpedRollAmplitude = this.lerpedRollAmplitude + (target - this.lerpedRollAmplitude) * ampLerpRate * ts;
      double t = Math.max(period, 4.0);
      this.rollPhase += (Math.PI * 2) / t * ts;
      if (this.rollPhase > Math.PI * 2) {
         this.rollPhase -= Math.PI * 2;
      }

      double wave = Math.sin(this.rollPhase) + 0.45 * Math.sin(0.618 * this.rollPhase + 1.7);
      this.rollAngle = Math.toRadians(this.lerpedRollAmplitude) * wave / 1.45;
   }

   public double lerpedCoupledPivot(double coupleRatio) {
      return TaovMinecraftUtils.computeCoupled(this.lerpedThrust, this.lerpedPivot, coupleRatio);
   }
}
