package com.verr1.taov.blocks.ai_helm;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.util.TaovMinecraftUtils;

public class HelmControlContext {
   public double lerpedThrust = 0.0;
   public double lerpedPivot = 0.0;

   public void update(double accelRateFwd, double thrust, double maxAccelFwd, double accelRatePvt, double pivot, double maxAccelPvt, double ts) {
      this.lerpedThrust = this.lerpedThrust + MathUtils.clamp(accelRateFwd * (thrust - this.lerpedThrust), maxAccelFwd) * ts;
      this.lerpedPivot = this.lerpedPivot + MathUtils.clamp(accelRatePvt * (pivot - this.lerpedPivot), maxAccelPvt) * ts;
      this.lerpedPivot = Double.isNaN(this.lerpedPivot) ? 0.0 : this.lerpedPivot;
      this.lerpedThrust = Double.isNaN(this.lerpedThrust) ? 0.0 : this.lerpedThrust;
   }

   public double lerpedCoupledPivot(double coupleRatio) {
      return TaovMinecraftUtils.computeCoupled(this.lerpedThrust, this.lerpedPivot, coupleRatio);
   }
}
