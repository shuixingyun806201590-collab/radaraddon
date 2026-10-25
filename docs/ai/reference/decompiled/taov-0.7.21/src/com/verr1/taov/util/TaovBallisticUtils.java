package com.verr1.taov.util;

public class TaovBallisticUtils {
   private static final double EULER = Math.E;
   private static final double MIN_Z = -0.36787944117144233;
   private static final int MAX_ITERS = 40;
   private static final double TOL = 1.0E-14;

   public static double solveW(double dy, double theta, double g, double v, double cd) {
      double gS = 400.0 * g;
      double cdT = (1.0 - cd) / 0.05;
      double c = Math.cos(theta);
      if (Math.abs(c) < 1.0E-12) {
         return Double.NaN;
      } else {
         double denom = v / cdT;
         double K1 = 1.0 / (c * denom);
         double K0 = 1.0 + 5.0 / denom;
         double a = gS / (cdT * v * c) + Math.tan(theta);
         double b = gS / (cdT * cdT);
         double d = -(gS / cdT) * 5.0 / v + 2.0 - dy;
         if (Math.abs(a) < 1.0E-14) {
            double E = Math.exp(-d / b);
            double w = (K0 - E) / K1;
            return validateW(w, K0, K1) ? w : Double.NaN;
         } else {
            double A = K0 / K1;
            double C = -a / b;
            double E = Math.exp(-d / b);
            double B = -E / K1;
            double z = -C * B * Math.exp(C * A);
            double W0 = lambertW0(z);
            double w = A - 1.0 / C * W0;
            if (validateW(w, K0, K1)) {
               return w;
            } else {
               if (z >= -0.36787944117144233 && z < 0.0) {
                  double Wm1 = lambertWm1(z);
                  double w2 = A - 1.0 / C * Wm1;
                  if (validateW(w2, K0, K1)) {
                     return w2;
                  }
               }

               return Double.NaN;
            }
         }
      }
   }

   private static boolean validateW(double w, double K0, double K1) {
      if (!Double.isFinite(w)) {
         return false;
      } else if (w < 0.0) {
         return false;
      } else {
         double inner = K0 - K1 * w;
         return inner > 0.0 && Double.isFinite(inner);
      }
   }

   public static double lambertW0(double z) {
      if (z < -0.36787944117144233) {
         return Double.NaN;
      } else if (z == 0.0) {
         return 0.0;
      } else {
         double w = initialGuessW0(z);
         return halleyIter(z, w);
      }
   }

   public static double lambertWm1(double z) {
      if (z >= -0.36787944117144233 && z < 0.0) {
         double w = initialGuessWm1(z);
         return halleyIter(z, w);
      } else {
         return Double.NaN;
      }
   }

   private static double halleyIter(double z, double w0) {
      double w = w0;

      for (int i = 0; i < 40; i++) {
         double ew = Math.exp(w);
         double wew = w * ew;
         double f = wew - z;
         double wp1 = w + 1.0;
         double denom = ew * wp1 - 0.5 * (wp1 + 1.0) * f / wp1;
         if (denom == 0.0) {
            denom = ew * wp1;
         }

         double dw = f / denom;
         double wNext = w - dw;
         if (!Double.isFinite(wNext)) {
            double f1 = ew * wp1;
            double f2 = ew * (w + 2.0);
            double halley = 2.0 * f * f1 / (2.0 * f1 * f1 - f * f2);
            wNext = w - halley;
         }

         if (Math.abs(wNext - w) <= 1.0E-14 * Math.max(1.0, Math.abs(wNext))) {
            return wNext;
         }

         w = wNext;
      }

      return w;
   }

   private static double initialGuessW0(double z) {
      if (z >= 8.0) {
         return Math.log(z) - Math.log(Math.log(z));
      } else if (z > -0.3) {
         return z;
      } else {
         double q = z + 0.36787944117144233;
         q = z + 0.36787944117144233;
         double t = Math.sqrt(Math.max(0.0, 5.43656365691809 * q));
         return -1.0 + t - t * t / 3.0;
      }
   }

   private static double initialGuessWm1(double z) {
      double q = z + 0.36787944117144233;
      double t = Math.sqrt(Math.max(0.0, 5.43656365691809 * q));
      double w = -1.0 - t - t * t / 3.0;
      if (z > -0.001) {
         w = Math.log(-z);
      }

      return w;
   }
}
