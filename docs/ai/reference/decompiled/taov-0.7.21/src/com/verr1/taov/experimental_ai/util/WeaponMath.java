package com.verr1.taov.experimental_ai.util;

import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class WeaponMath {
   public static final String VALID = "valid";
   public static final String NO_SOLUTION = "no_solution";
   public static final String FAIL_TO_COVERAGE = "fail_to_coverage";
   private static final double SEARCH_STEP = 0.05;
   private static final double SEARCH_LIMIT = 60.0;
   private static final double SOLVE_TOLERANCE = 1.0E-4;

   private WeaponMath() {
   }

   @NotNull
   public static ImpactResult rocketImpact(
      @NotNull Vector3dc tossVelocity,
      @NotNull Vector3dc tossPosition,
      double targetY,
      double drag,
      double gravity,
      double thrust,
      int thrustTimeTicks,
      double steadyStateVelocity
   ) {
      WeaponMath.RocketFlightResult result = rocketPoweredFlight(
         tossVelocity, tossPosition, targetY, drag, gravity, thrust, thrustTimeTicks, steadyStateVelocity
      );
      if (result.arrived()) {
         return new ImpactResult(result.endPosition(), result.timeSeconds(), "valid");
      } else {
         ImpactResult ballistic = BombMath.bombImpact(result.endVelocity(), result.endPosition(), targetY, drag, gravity);
         return new ImpactResult(ballistic.impact(), ballistic.t() + result.timeSeconds(), ballistic.status());
      }
   }

   public static double torpedoDistanceAtTime(
      double timeSeconds, double horizontalVelocity, double verticalVelocity, double steadyStateVelocity, double deltaY, double drag, double gravity
   ) {
      double dropTime = dropTime(verticalVelocity, deltaY, drag, gravity, false);
      return dropTime < 0.0
         ? 0.0
         : BombMath.flatDistance(horizontalVelocity, Math.min(timeSeconds, dropTime), drag) + Math.max(0.0, timeSeconds - dropTime) * steadyStateVelocity;
   }

   public static double bouncerDistanceAtTime(
      double timeSeconds, double horizontalVelocity, double verticalVelocity, double deltaY, double drag, double gravity
   ) {
      double elapsed = 0.0;
      double horizontalCurrent = horizontalVelocity;
      double verticalCurrent = verticalVelocity;
      double distance = 0.0;
      double elasticity = 0.8;

      for (int bounce = 0; bounce < 3; bounce++) {
         double dropTime = dropTime(verticalCurrent, bounce == 0 ? deltaY : 0.0, drag, gravity, true);
         if (dropTime < 0.0) {
            return distance;
         }

         if (elapsed + dropTime > timeSeconds) {
            return distance + BombMath.flatDistance(horizontalCurrent, timeSeconds - elapsed, drag);
         }

         distance += BombMath.flatDistance(horizontalCurrent, dropTime, drag);
         elapsed += dropTime;
         verticalCurrent = verticalVelocityAfter(verticalCurrent, dropTime, drag, gravity) * -elasticity;
         horizontalCurrent = horizontalVelocityAfter(horizontalCurrent, dropTime, drag);
      }

      return distance;
   }

   @NotNull
   public static WeaponMath.RootSolveResult binaryThenNewtonSolve(
      @NotNull DoubleUnaryOperator function,
      double xl,
      double xr,
      double binaryTolerance,
      double numericTolerance,
      double numericGradientStep,
      int binaryMaxIterations,
      int numericMaxIterations
   ) {
      WeaponMath.BracketSolveResult bracket = binarySolve(function, xl, xr, binaryTolerance, binaryMaxIterations);
      if (!"valid".equals(bracket.status())) {
         return new WeaponMath.RootSolveResult(0.0, bracket.status());
      } else {
         WeaponMath.NewtonSolveResult refined = newtonSolve(function, bracket.value(), numericTolerance, numericGradientStep, numericMaxIterations);
         return new WeaponMath.RootSolveResult(refined.value(), refined.loss() > numericTolerance ? "fail_to_coverage" : "valid");
      }
   }

   @NotNull
   private static WeaponMath.RocketFlightResult rocketPoweredFlight(
      @NotNull Vector3dc velocity,
      @NotNull Vector3dc position,
      double targetY,
      double drag,
      double gravity,
      double thrust,
      int thrustTimeTicks,
      double steadyStateVelocity
   ) {
      Vector3d velocityCurrent = new Vector3d(velocity).mul(0.05);
      Vector3d positionCurrent = new Vector3d(position);
      double previousY = positionCurrent.y();

      for (int tick = 0; tick < thrustTimeTicks; tick++) {
         double speed = velocityCurrent.length();
         double dragAccel = thrust * (speed - steadyStateVelocity) + drag * speed;
         Vector3d accel = VecMath.normalizeOrDefault(velocityCurrent, new Vector3d(0.0, 0.0, 1.0)).mul(-dragAccel).add(0.0, gravity, 0.0);
         positionCurrent.add(velocityCurrent).add(new Vector3d(accel).mul(0.5));
         velocityCurrent.add(accel);
         if ((positionCurrent.y() - targetY) * (previousY - targetY) < 0.0) {
            return new WeaponMath.RocketFlightResult(positionCurrent, velocityCurrent.mul(20.0, new Vector3d()), (double)tick * 0.05, true);
         }

         previousY = positionCurrent.y();
      }

      return new WeaponMath.RocketFlightResult(positionCurrent, velocityCurrent.mul(20.0, new Vector3d()), (double)thrustTimeTicks * 0.05, false);
   }

   private static double dropTime(double verticalVelocity, double deltaY, double drag, double gravity, boolean avoidZeroRoot) {
      double previousTime = avoidZeroRoot ? 0.05 : 0.0;
      double previousValue = BombMath.dropDistance(previousTime, verticalVelocity, drag, gravity) - deltaY;
      if (!avoidZeroRoot && Math.abs(previousValue) <= 1.0E-4) {
         return 0.0;
      } else {
         for (double time = previousTime + 0.05; time <= 60.0; time += 0.05) {
            double value = BombMath.dropDistance(time, verticalVelocity, drag, gravity) - deltaY;
            if (!avoidZeroRoot && Math.abs(value) <= 1.0E-4) {
               return time;
            }

            if (Math.signum(previousValue) != Math.signum(value)) {
               return bisectDropTime(verticalVelocity, deltaY, drag, gravity, previousTime, time);
            }

            previousTime = time;
            previousValue = value;
         }

         return -1.0;
      }
   }

   private static double bisectDropTime(double verticalVelocity, double deltaY, double drag, double gravity, double low, double high) {
      double left = low;
      double right = high;
      double leftValue = BombMath.dropDistance(low, verticalVelocity, drag, gravity) - deltaY;

      for (int i = 0; i < 40; i++) {
         double mid = (left + right) * 0.5;
         double midValue = BombMath.dropDistance(mid, verticalVelocity, drag, gravity) - deltaY;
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

   @NotNull
   private static WeaponMath.BracketSolveResult binarySolve(@NotNull DoubleUnaryOperator function, double xl, double xr, double tolerance, int maxIterations) {
      double leftValue = function.applyAsDouble(xl);
      double rightValue = function.applyAsDouble(xr);
      if (leftValue * rightValue > 0.0) {
         return new WeaponMath.BracketSolveResult(Double.NaN, "no_solution");
      } else {
         double left = xl;
         double right = xr;

         for (int i = 0; i < maxIterations; i++) {
            double middle = (left + right) * 0.5;
            double middleValue = function.applyAsDouble(middle);
            if (Math.abs(middleValue) < tolerance || (right - left) * 0.5 < tolerance) {
               return new WeaponMath.BracketSolveResult(middle, "valid");
            }

            if (leftValue * middleValue < 0.0) {
               right = middle;
            } else {
               left = middle;
               leftValue = middleValue;
            }
         }

         return new WeaponMath.BracketSolveResult((left + right) * 0.5, "valid");
      }
   }

   @NotNull
   private static WeaponMath.NewtonSolveResult newtonSolve(
      @NotNull DoubleUnaryOperator function, double guess, double tolerance, double gradientStep, int maxIterations
   ) {
      double x = guess;
      double value = function.applyAsDouble(guess);

      for (int i = 0; i < maxIterations; i++) {
         if (Math.abs(value) < tolerance) {
            return new WeaponMath.NewtonSolveResult(x, Math.abs(value));
         }

         double x1 = x + gradientStep;
         double x2 = x - gradientStep;
         double value1 = function.applyAsDouble(x1);
         double value2 = function.applyAsDouble(x2);
         double denominator = value1 - value2;
         if (Math.abs(denominator) < 1.0E-8) {
            break;
         }

         x -= value * ((x1 - x2) / denominator);
         value = function.applyAsDouble(x);
      }

      return new WeaponMath.NewtonSolveResult(x, Math.abs(value));
   }

   private static double horizontalVelocityAfter(double initialVelocity, double timeSeconds, double drag) {
      double tickVelocity = initialVelocity / 20.0;
      double tickTime = timeSeconds * 20.0;
      return tickVelocity * Math.pow(1.0 - drag, tickTime) * 20.0;
   }

   private static double verticalVelocityAfter(double initialVelocity, double timeSeconds, double drag, double gravity) {
      double tickVelocity = initialVelocity / 20.0;
      double tickTime = timeSeconds * 20.0;
      double a = 1.0 - drag;
      double gravityOverDrag = gravity / drag;
      return ((tickVelocity - gravityOverDrag) * Math.pow(a, tickTime) + gravityOverDrag) * 20.0;
   }

   private static record BracketSolveResult(double value, String status) {
   }

   private static record NewtonSolveResult(double value, double loss) {
   }

   private static record RocketFlightResult(Vector3d endPosition, Vector3d endVelocity, double timeSeconds, boolean arrived) {
   }

   public static record RootSolveResult(double value, String status) {
      public RootSolveResult(double value, String status) {
         value = Math.max(0.0, value);
         status = status == null ? "no_solution" : status;
         this.value = value;
         this.status = status;
      }
   }
}
