package com.verr1.taov.foundation.ai.context;

import com.verr1.controlcraft.utils.MathUtils;
import org.joml.Vector3dc;

public class StuckScoreCalculator {
   private int stuckScore = 0;

   public int update(Vector3dc velocity, double thresh, int max) {
      this.stuckScore = this.stuckScore + (velocity.length() < thresh ? 1 : -3);
      this.stuckScore = MathUtils.clamp(this.stuckScore, 0, max);
      return this.stuckScore;
   }

   public int peek() {
      return this.stuckScore;
   }

   public int set(int value) {
      this.stuckScore = MathUtils.clamp(value, 0, Integer.MAX_VALUE);
      return this.stuckScore;
   }

   public void reset() {
      this.stuckScore = 0;
   }
}
