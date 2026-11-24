package com.verr1.taov.blocks.player_helm;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovMinecraftUtils;

public class PlayerHelmControlContext {
   public double lerpedThrust = 0.0;
   public double lerpedPivot = 0.0;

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
      double actualMaxPivot = maxPivotCtx * (0.75 * (maxThrustCtx - this.lerpedThrust) / maxThrustCtx + 0.25);
      this.lerpedPivot = TaovMathUtils.saturateDouble(this.lerpedPivot, actualMaxPivot, -actualMaxPivot);
   }

   public double lerpedCoupledPivot(double coupleRatio) {
      return TaovMinecraftUtils.computeCoupled(this.lerpedThrust, this.lerpedPivot, coupleRatio);
   }
}
