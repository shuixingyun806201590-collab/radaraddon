package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatResult;
import com.verr1.taov.experimental_ai.util.VecMath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

@AIConfigScope
public final class AirProjectileThreatProfile {
   @AIParam(
      key = "enabled",
      description = "Enable projectile threat analysis and correction in the flat attack pipeline."
   )
   private boolean enabled = true;
   @AIParam(
      key = "maxUrgentThreats",
      description = "Maximum number of projectile threats kept for avoidance solving.",
      min = 1.0
   )
   private int maxUrgentThreats = 2;
   @AIParam(
      key = "threatTtcThreshold",
      description = "Treat projectiles as dangerous when their TTC falls below this threshold, in ticks.",
      min = 0.0
   )
   private double threatTtcThreshold = 30.0;
   @AIParam(
      key = "closestApproachThreshold",
      description = "Treat projectiles as dangerous when their closest approach distance falls below this threshold, in blocks.",
      min = 0.0
   )
   private double closestApproachThreshold = 12.0;
   @AIParam(
      key = "velocityBlend",
      description = "Blend between current velocity (0) and desired velocity (1) when building the projectile avoidance self model.",
      min = 0.0,
      max = 1.0
   )
   private double velocityBlend = 0.7;
   @AIParam(
      key = "outputBlend",
      description = "Blend between intended direction (0) and projectile avoidance direction (1) when a threat is active.",
      min = 0.0,
      max = 1.0
   )
   private double outputBlend = 0.85;
   @AIParam(
      key = "holdTicks",
      description = "Keep using the last projectile avoidance result for a few ticks after the immediate threat disappears.",
      min = 0.0
   )
   private int holdTicks = 4;

   public boolean enabled() {
      return this.enabled;
   }

   public int maxUrgentThreats() {
      return this.maxUrgentThreats;
   }

   public double threatTtcThreshold() {
      return this.threatTtcThreshold;
   }

   public double closestApproachThreshold() {
      return this.closestApproachThreshold;
   }

   public double velocityBlend() {
      return this.velocityBlend;
   }

   public int holdTicks() {
      return this.holdTicks;
   }

   public AirProjectileThreatProfile.ProjectileThreatCorrectionResult apply(Vector3dc intendedDirection, AirProjectileThreatResult threat) {
      Vector3d intended = VecMath.normalizeOrDefault(intendedDirection, new Vector3d(0.0, 0.0, 1.0));
      if (this.enabled && threat != null && threat.hasThreat()) {
         double blend = threat.held() ? this.outputBlend * 0.5 : this.outputBlend;
         Vector3d corrected = new Vector3d(intended)
            .lerp(VecMath.normalizeOrDefault(threat.rawAvoidanceDirection(), intended), Math.max(0.0, Math.min(1.0, blend)));
         corrected = VecMath.normalizeOrDefault(corrected, intended);
         return new AirProjectileThreatProfile.ProjectileThreatCorrectionResult(corrected, true, threat.reason());
      } else {
         return new AirProjectileThreatProfile.ProjectileThreatCorrectionResult(intended, false, "projectile_inactive");
      }
   }

   public static record ProjectileThreatCorrectionResult(Vector3d direction, boolean active, String reason) {
   }
}
