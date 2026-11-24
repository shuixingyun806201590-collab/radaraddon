package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class AirFlatProbeDirectionProfile {
   @AIParam(
      key = "enabled",
      description = "Whether terrain and avoidance probe paths should be shaped from the current motion direction toward the desired guidance direction before building straight probe spines."
   )
   private boolean enabled = true;
   @AIParam(
      key = "minimumMotionSpeed",
      description = "Minimum horizontal speed required before probe shaping uses the current velocity direction instead of falling back to the current nose direction.",
      min = 0.0
   )
   private double minimumMotionSpeed = 8.0;
   @AIParam(
      key = "maxAlignYawRad",
      description = "Maximum horizontal yaw step applied when rotating the current motion direction toward the desired guidance direction for probe-path construction, in radians.",
      min = 0.0,
      max = 3.15
   )
   private double maxAlignYawRad = Math.toRadians(40.0);

   public boolean enabled() {
      return this.enabled;
   }

   public double minimumMotionSpeed() {
      return this.minimumMotionSpeed;
   }

   public double maxAlignYawRad() {
      return this.maxAlignYawRad;
   }
}
