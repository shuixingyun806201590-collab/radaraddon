package com.verr1.taov.unstable.ai.game.cruiser;

import com.verr1.controlcraft.utils.MathUtils;

public class CruiseState {
   double yVariant = 0.0;
   double latestY = 0.0;
   double range = 60.0;

   public CruiseState newY(double y) {
      if (Math.abs(y - this.latestY) < 10.0) {
         this.yVariant = MathUtils.clamp(y - this.latestY + this.yVariant, -this.range, this.range);
      }

      this.latestY = y;
      return this;
   }

   public double cruiseRatio() {
      return Math.sqrt(1.001 - 0.6 * this.yVariant / this.range);
   }
}
