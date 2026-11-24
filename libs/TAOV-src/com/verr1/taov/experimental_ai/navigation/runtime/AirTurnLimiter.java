package com.verr1.taov.experimental_ai.navigation.runtime;

import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.util.PivotMath;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

@AIConfigScope("navigation.turnLimiter")
public final class AirTurnLimiter {
   @AIParam(
      key = "enabled",
      description = "Enable dynamic turn-rate limiting before writing command direction."
   )
   private boolean enabled = false;
   @AIParam(
      key = "turnRateScale",
      description = "Scale applied to the maximum achievable turn rate. Values above 1 trade speed for stronger turning.",
      min = 0.0,
      max = 2.0
   )
   private double turnRateScale = 0.8;
   @AIParam(
      key = "maxDivePitchRad",
      description = "Maximum allowed downward pitch angle after limiting, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double maxDivePitchRad = Math.toRadians(45.0);
   @AIParam(
      key = "surfaceProtectClearance",
      description = "When altitude is below this clearance, clamp nose-down commands.",
      min = 0.0
   )
   private double surfaceProtectClearance = 14.0;
   @AIParam(
      key = "surfaceProtectPitchRad",
      description = "Minimum pitch allowed while surface protection is active, in radians.",
      min = -1.57,
      max = 1.57
   )
   private double surfaceProtectPitchRad = 0.0;

   public Vector3dc limit(
      Vector3dc desiredDirection,
      double requestedTurnRateScale,
      Vector3dc currentFront,
      Vector3dc currentVelocity,
      Vector3dc currentAngularVelocity,
      Quaterniondc quaternionToWorld,
      double currentAltitude,
      IAirParamsContext params
   ) {
      Vector3d desired = VecMath.normalizeOrDefault(desiredDirection, currentFront);
      if (this.enabled) {
         desired = this.clampPitch(desired, -this.maxDivePitchRad);
         if (currentAltitude <= this.surfaceProtectClearance) {
            desired = this.clampPitch(desired, this.surfaceProtectPitchRad);
         }
      }

      if (params != null && currentFront != null && quaternionToWorld != null && currentVelocity != null && currentAngularVelocity != null) {
         double pivot = PivotMath.dynamicPivotRate0(
            desired, currentFront, currentVelocity, currentAngularVelocity, quaternionToWorld, params, this.resolveTurnRateScale(requestedTurnRateScale)
         );
         Vector3d limited = PivotMath.computeView(currentFront, desired, pivot);
         if (this.enabled) {
            limited = this.clampPitch(limited, -this.maxDivePitchRad);
            if (currentAltitude <= this.surfaceProtectClearance) {
               limited = this.clampPitch(limited, this.surfaceProtectPitchRad);
            }
         }

         return limited;
      } else {
         return desired;
      }
   }

   private double resolveTurnRateScale(double requestedTurnRateScale) {
      return Double.isFinite(requestedTurnRateScale) ? VecMath.clamp(requestedTurnRateScale, 0.0, 2.0) : VecMath.clamp(this.turnRateScale, 0.0, 2.0);
   }

   public boolean enabled() {
      return this.enabled;
   }

   public double turnRateScale() {
      return this.turnRateScale;
   }

   public double maxDivePitchRad() {
      return this.maxDivePitchRad;
   }

   public double surfaceProtectClearance() {
      return this.surfaceProtectClearance;
   }

   public double surfaceProtectPitchRad() {
      return this.surfaceProtectPitchRad;
   }

   private Vector3d clampPitch(Vector3dc direction, double minPitchRad) {
      Vector3d normalized = VecMath.normalizeOrDefault(direction, new Vector3d(0.0, 0.0, 1.0));
      double horizontal = Math.sqrt(normalized.x() * normalized.x() + normalized.z() * normalized.z());
      double pitch = Math.atan2(normalized.y(), Math.max(horizontal, 1.0E-8));
      double clampedPitch = Math.max(minPitchRad, pitch);
      double yaw = VecMath.yawOf(normalized);
      return VecMath.fromYawPitch(yaw, clampedPitch).normalize();
   }
}
