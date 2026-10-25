package com.verr1.taov.experimental_ai.util;

import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.numeric.Optimizers;
import com.verr1.taov.foundation.ai.numeric.results.FsolveResult;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class PivotMath {
   private static final double SPEED_THRESHOLD = 0.75;

   private PivotMath() {
   }

   @NotNull
   public static Vector3d computeView(@NotNull Vector3dc currentFront, @NotNull Vector3dc desiredDirection, double deltaAngle) {
      Vector3d head = VecMath.normalizeOrDefault(currentFront, new Vector3d(0.0, 0.0, 1.0));
      Vector3d rel = VecMath.normalizeOrDefault(desiredDirection, head);
      Vector3d axis = rel.cross(head, new Vector3d());
      Vector3d axisNorm = VecMath.normalizeOrDefault(axis, new Vector3d(0.0, 1.0, 0.0));
      double angle = rel.angle(head);
      double clampedDelta = Math.min(deltaAngle, angle);
      Vector3d view = head.rotateAxis(-clampedDelta, axisNorm.x(), axisNorm.y(), axisNorm.z(), new Vector3d());
      return VecMath.normalizeOrDefault(view, head);
   }

   public static double dynamicPivotRate0(
      Vector3dc desireDirection,
      Vector3dc currentFront,
      Vector3dc currentVelocity,
      Vector3dc currentAngularVelocity,
      Quaterniondc quaternionToWorld,
      IAirParamsContext params,
      double turnRate
   ) {
      Quaterniondc w2s = quaternionToWorld.conjugate(new Quaterniond());
      double angle = desireDirection.angle(currentFront);
      double wm = AIAirForceInducer.wm(currentVelocity, currentAngularVelocity, quaternionToWorld, params);
      Function<Double, Double> angleToW = a -> {
         Vector3dc nextView_sc = w2s.transform(computeView(currentFront, desireDirection, a));
         Vector3dc ryp = AirController.computeRYP(nextView_sc, quaternionToWorld, params).setComponent(0, 0.0);
         return ryp.length() - wm * turnRate;
      };
      if (angleToW.apply(angle) < 0.0) {
         return angle;
      } else {
         FsolveResult res = Optimizers.fsolve(angleToW, 0.01, 0.01, 0.001, 20);
         return res.loss() < 0.01 && res.value() > 0.0 ? res.value() : 0.0;
      }
   }

   public static double dynamicPivotRate(
      @NotNull Vector3dc desiredDirection,
      @NotNull Vector3dc currentFront,
      @NotNull Vector3dc currentVelocity,
      @NotNull Vector3dc currentAngularVelocity,
      @NotNull Quaterniondc quaternionToWorld,
      @NotNull IAirParamsContext params,
      double turnRateScale
   ) {
      Vector3d desired = VecMath.normalizeOrDefault(desiredDirection, currentFront);
      Vector3d head = VecMath.normalizeOrDefault(currentFront, desired);
      double angle = desired.angle(head);
      if (angle < 1.0E-8) {
         return 0.0;
      } else {
         Quaterniondc worldToShip = quaternionToWorld.conjugate(new Quaterniond());
         double maxCommandMagnitude = maxTurnRate(currentVelocity, currentAngularVelocity, worldToShip, params) * VecMath.clamp(turnRateScale, 0.0, 2.0);
         if (maxCommandMagnitude <= 1.0E-8) {
            return 0.0;
         } else if (commandMagnitude(angle, desired, head, worldToShip, quaternionToWorld, params) <= maxCommandMagnitude) {
            return angle;
         } else {
            double low = 0.0;
            double high = angle;

            for (int i = 0; i < 24; i++) {
               double mid = (low + high) * 0.5;
               if (commandMagnitude(mid, desired, head, worldToShip, quaternionToWorld, params) <= maxCommandMagnitude) {
                  low = mid;
               } else {
                  high = mid;
               }
            }

            return low;
         }
      }
   }

   private static double commandMagnitude(
      double deltaAngle, Vector3dc desiredDirection, Vector3dc currentFront, Quaterniondc worldToShip, Quaterniondc quaternionToWorld, IAirParamsContext params
   ) {
      Vector3d nextViewWorld = computeView(currentFront, desiredDirection, deltaAngle);
      Vector3d nextViewShip = worldToShip.transform(nextViewWorld, new Vector3d());
      Vector3d coerced = coerceForward(nextViewShip);
      double gain = params.generalGain();
      double yaw = params.gainYaw() * gain * coerced.x();
      double pitch = -params.gainPitch() * gain * coerced.y();
      double aggressiveRoll = -params.gainAggressiveRoll() * gain * coerced.x();
      double levelingRoll = -params.gainLevelingRoll() * gain * quaternionToWorld.transform(new Vector3d(1.0, 0.0, 0.0)).y();
      double angle = coerced.angle(new Vector3d(0.0, 0.0, 1.0));
      double rate = VecMath.clamp(VecMath.reverseLerp(0.0, Math.toRadians(params.angleTolerance()), angle), 0.0, 1.0);
      double roll = VecMath.lerp(rate, levelingRoll, aggressiveRoll);
      return new Vector3d(roll, yaw, pitch).setComponent(0, 0.0).length();
   }

   private static double maxTurnRate(Vector3dc currentVelocity, Vector3dc currentAngularVelocity, Quaterniondc worldToShip, IAirParamsContext params) {
      double idealSpeed = Math.max(params.idealSpeed(), 1.0E-6);
      double forwardSpeed = VecMath.clamp(worldToShip.transform(currentVelocity, new Vector3d()).z(), 0.0, idealSpeed);
      double ratio = Math.abs(forwardSpeed / idealSpeed);
      double maxYawPitch = Math.hypot(params.maxPitchOmega(), params.maxYawOmega());
      return ratio < 0.75 ? Math.pow(ratio / 0.75, 2.0) * maxYawPitch : maxYawPitch;
   }

   @NotNull
   private static Vector3d coerceForward(@NotNull Vector3dc viewShip) {
      if (viewShip.z() > 0.0) {
         return new Vector3d(viewShip);
      } else {
         double yzLength = Math.sqrt(viewShip.y() * viewShip.y() + viewShip.z() * viewShip.z());
         return new Vector3d(viewShip.x(), yzLength * Math.signum(viewShip.y()), 0.0);
      }
   }
}
