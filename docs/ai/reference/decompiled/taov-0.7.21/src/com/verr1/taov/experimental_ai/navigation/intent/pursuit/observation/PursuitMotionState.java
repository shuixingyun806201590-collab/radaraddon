package com.verr1.taov.experimental_ai.navigation.intent.pursuit.observation;

import org.joml.Vector3d;

public record PursuitMotionState(Vector3d frontDirection, Vector3d motionDirection, double frontAngle, double frontPitchRad, double maxTurnRate) {
   public boolean hasTurnModel() {
      return !Double.isNaN(this.maxTurnRate);
   }

   public boolean hasUsableTurnRate() {
      return this.hasTurnModel() && this.maxTurnRate > 0.001;
   }
}
