package com.verr1.taov.blocks.player_helm;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovMinecraftUtils;

public class PlayerHelmControlContext {
   public double lerpedThrust = (double)0.0F;
   public double lerpedPivot = (double)0.0F;

   public void update(double accelRateFwd, double thrust, double maxAccelFwd, double accelRatePvt, double pivot, double maxAccelPvt, double ts, double maxPivotCtx, double maxThrustCtx) {
      this.lerpedPivot += MathUtils.clamp(accelRatePvt * (pivot - this.lerpedPivot), maxAccelPvt) * ts;
      double maxThrustPenalty = Math.max((double)1.0F - (double)0.5F * Math.abs(this.lerpedPivot) / (maxPivotCtx + 0.01), (double)0.0F);
      this.lerpedThrust += MathUtils.clamp(accelRateFwd * (thrust * maxThrustPenalty - this.lerpedThrust), maxAccelFwd * ((double)1.0F - (double)0.5F * Math.abs(this.lerpedThrust) / (maxThrustCtx + (double)1.0F))) * ts;
      double actualMaxPivot = maxPivotCtx * ((double)0.75F * (maxThrustCtx - this.lerpedThrust) / maxThrustCtx + (double)0.25F);
      this.lerpedPivot = TaovMathUtils.saturateDouble(this.lerpedPivot, actualMaxPivot, -actualMaxPivot);
   }

   public double lerpedCoupledPivot(double coupleRatio) {
      return TaovMinecraftUtils.computeCoupled(this.lerpedThrust, this.lerpedPivot, coupleRatio);
   }
}
