package com.verr1.taov.experimental_ai.util;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class BombMath {
   public static final String VALID = "valid";
   public static final String NO_SOLUTION = "no_solution";
   private static final double SEARCH_STEP = 0.05;
   private static final double SEARCH_LIMIT = 60.0;
   private static final double SOLVE_TOLERANCE = 1.0E-4;

   private BombMath() {
   }

   @NotNull
   public static ImpactResult bombImpact(@NotNull Vector3dc tossVelocity, @NotNull Vector3dc tossPosition, double targetY, double drag, double gravity) {
      double dy = targetY - tossPosition.y();
      double hitTime = dropTime(tossVelocity.y(), dy, drag, gravity);
      if (hitTime < 0.0) {
         return new ImpactResult(new Vector3d(tossPosition).setComponent(1, targetY), 0.0, "no_solution");
      } else {
         Vector3d velocityXz = new Vector3d(tossVelocity.x(), 0.0, tossVelocity.z());
         double flatDistance = flatDistance(velocityXz.length(), hitTime, drag);
         Vector3d flatOffset = VecMath.normalizeOrDefault(velocityXz, new Vector3d(0.0, 0.0, 1.0)).mul(flatDistance);
         Vector3d impact = new Vector3d(tossPosition).add(flatOffset).setComponent(1, targetY);
         return new ImpactResult(impact, hitTime, "valid");
      }
   }

   public static double flatDistance(double speed, double timeSeconds, double drag) {
      double tickSpeed = speed / 20.0;
      double tickTime = timeSeconds * 20.0;
      double a = 1.0 - drag;
      double b = 1.0 - 0.5 * drag;
      return b * tickSpeed * (1.0 - Math.pow(a, tickTime)) / drag;
   }

   public static double dropDistance(double timeSeconds, double verticalSpeed, double drag, double gravity) {
      double tickVerticalSpeed = verticalSpeed / 20.0;
      double tickTime = timeSeconds * 20.0;
      double a = 1.0 - drag;
      double b = 1.0 - 0.5 * drag;
      double gravityOverDrag = gravity / drag;
      return b * (tickVerticalSpeed - gravityOverDrag) * (1.0 - Math.pow(a, tickTime)) / drag + b * gravityOverDrag * tickTime + 0.5 * gravity * tickTime;
   }

   private static double dropTime(double verticalSpeed, double deltaY, double drag, double gravity) {
      double previousTime = 0.0;
      double previousValue = dropDistance(previousTime, verticalSpeed, drag, gravity) - deltaY;
      if (Math.abs(previousValue) <= 1.0E-4) {
         return 0.0;
      } else {
         for (double time = 0.05; time <= 60.0; time += 0.05) {
            double value = dropDistance(time, verticalSpeed, drag, gravity) - deltaY;
            if (Math.abs(value) <= 1.0E-4) {
               return time;
            }

            if (Math.signum(previousValue) != Math.signum(value)) {
               return bisectRoot(verticalSpeed, deltaY, drag, gravity, previousTime, time);
            }

            previousTime = time;
            previousValue = value;
         }

         return -1.0;
      }
   }

   private static double bisectRoot(double verticalSpeed, double deltaY, double drag, double gravity, double low, double high) {
      double left = low;
      double right = high;
      double leftValue = dropDistance(low, verticalSpeed, drag, gravity) - deltaY;

      for (int i = 0; i < 40; i++) {
         double mid = (left + right) * 0.5;
         double midValue = dropDistance(mid, verticalSpeed, drag, gravity) - deltaY;
         if (Math.abs(midValue) <= 1.0E-4) {
            return mid;
         }

         if (Math.signum(leftValue) == Math.signum(midValue)) {
            left = mid;
            leftValue = midValue;
         } else {
            right = mid;
         }
      }

      return (left + right) * 0.5;
   }
}
