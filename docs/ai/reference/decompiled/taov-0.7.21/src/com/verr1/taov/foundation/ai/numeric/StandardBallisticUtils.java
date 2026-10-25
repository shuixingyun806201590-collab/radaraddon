package com.verr1.taov.foundation.ai.numeric;

import com.verr1.taov.foundation.ai.numeric.results.FsolveResult;
import com.verr1.taov.foundation.ai.numeric.results.OneNumericResult;
import java.util.function.Function;

public class StandardBallisticUtils {
   public static OneNumericResult dropTime(double vy, double dy, double c, double g, double tol, double grad, int iter, boolean bigger) {
      double discriminant = vy * vy + 2.0 * g * dy;
      if (discriminant < 0.0) {
         return new OneNumericResult(0.0, "negative discriminant");
      } else {
         double ig0 = (-Math.sqrt(discriminant) - vy) / (g * 20.0);
         double ig1 = (-Math.sqrt(discriminant) + vy) / (g * 20.0);
         Function<Double, Double> yt = t -> dropDistance(t, vy, c, g) - dy;
         FsolveResult r0 = Optimizers.fsolve(yt, tol, ig0, grad, iter);
         FsolveResult r1 = Optimizers.fsolve(yt, tol, ig1, grad, iter);
         boolean fail_0 = r0.loss() > tol;
         boolean fail_1 = r1.loss() > tol;
         boolean neg_0 = r0.value() < 0.0;
         boolean neg_1 = r1.value() < 0.0;
         double t0 = !fail_0 && !neg_0 ? r0.value() : Double.MAX_VALUE;
         double t1 = !fail_1 && !neg_1 ? r1.value() : Double.MAX_VALUE;
         if (t0 == Double.MAX_VALUE && t1 == Double.MAX_VALUE) {
            String msg0 = fail_0 ? "sol0 fail, " + r0.loss() : "sol0 < 0, " + r0.value();
            String msg1 = fail_1 ? "sol1 fail, " + r1.loss() : "sol1 < 0, " + r1.value();
            return new OneNumericResult(0.0, "[" + msg0 + " | " + msg1 + "]");
         } else if ((t0 != Double.MAX_VALUE || t1 == Double.MAX_VALUE) && (t0 == Double.MAX_VALUE || t1 != Double.MAX_VALUE)) {
            double v = bigger ? Math.max(t0, t1) : Math.min(t0, t1);
            return new OneNumericResult(v, "valid");
         } else {
            return new OneNumericResult(Math.min(t0, t1), "valid");
         }
      }
   }

   public static OneNumericResult dropTime(Function<Double, Double> distanceFunction, double dy, double x0, double tol, double grad, int iter) {
      Function<Double, Double> yt = distanceFunction.andThen(d -> d - dy);
      FsolveResult r = Optimizers.fsolve(yt, tol, x0, grad, iter);
      boolean fail = r.loss() > tol;
      boolean neg = r.value() < 0.0;
      if (!fail && !neg) {
         return new OneNumericResult(r.value(), "valid");
      } else {
         String msg0 = fail ? "sol0 fail, " + r.loss() : "sol0 < 0, " + r.value();
         return new OneNumericResult(0.0, "[" + msg0 + "]");
      }
   }

   public static double velocity(double vi, double t, double c, double a) {
      vi /= 20.0;
      t *= 20.0;
      double A = a / c;
      double a1 = 1.0 - c;
      return ((vi - A) * Math.pow(a1, t) + A) * 20.0;
   }

   public static double velocity(double vi, double t, double c, double a, double dr, double vss) {
      return velocity(vi, t, c + dr, a + dr * vss * 0.05);
   }

   public static double flatTime(double vh, double d, double c) {
      vh /= 20.0;
      double a = 1.0 - c;
      double b = 1.0 - 0.5 * c;
      return Math.log(1.0 - c * d / (b * vh)) / Math.log(a) / 20.0;
   }

   public static double flatDistance(double v, double t, double c) {
      v /= 20.0;
      t *= 20.0;
      double a = 1.0 - c;
      double b = 1.0 - 0.5 * c;
      return b * v * (1.0 - Math.pow(a, t)) / c;
   }

   public static double flatDistance(double v, double t, double c, double a) {
      return dropDistance(t, v, c, a);
   }

   public static double dropDistance(double t, double vy, double c, double g) {
      vy /= 20.0;
      t *= 20.0;
      double a = 1.0 - c;
      double b = 1.0 - 0.5 * c;
      double B = g / c;
      return b * (vy - B) * (1.0 - Math.pow(a, t)) / c + b * B * t + 0.5 * g * t;
   }
}
