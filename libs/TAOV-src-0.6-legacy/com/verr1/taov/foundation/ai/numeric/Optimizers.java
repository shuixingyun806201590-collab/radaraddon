package com.verr1.taov.foundation.ai.numeric;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleBiFunction;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction1N;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction22;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction2N;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction33;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction3N;
import com.verr1.taov.foundation.ai.numeric.results.FsolveResult;
import com.verr1.taov.foundation.ai.numeric.results.OneNumericResult;
import com.verr1.taov.foundation.ai.numeric.results.ThreeNumericResult;
import com.verr1.taov.foundation.ai.numeric.results.TwoNumericResult;
import java.util.function.Function;
import org.joml.Matrix3d;

public class Optimizers {
   public static FsolveResult fsolve(Function<Double, Double> function, double tol, double x0, double dx, int maxIter) {
      double f0 = function.apply(x0);

      for (int i = 0; i < maxIter; i++) {
         if (Math.abs(f0) < tol) {
            return new FsolveResult(x0, Math.abs(f0));
         }

         double x01 = x0 + dx;
         double x02 = x0 - dx;
         double f01 = function.apply(x01);
         double f02 = function.apply(x02);
         double x2 = x0 - f0 * MathUtils.safeDiv(x01 - x02, f01 - f02);
         x0 = x2;
         f0 = function.apply(x2);
      }

      return new FsolveResult(x0, Math.abs(f0));
   }

   public static FsolveResult bsolve(Function<Double, Double> function, double tol, double xl, double xr, int maxIter) {
      if (function.apply(xl) * function.apply(xr) > 0.0) {
         TaovMod.LOGGER.debug("Bsolve Invalid Range: f({})={}, f({})={}", new Object[]{xl, function.apply(xl), xr, function.apply(xr)});
         return new FsolveResult(Double.NaN, Double.NaN);
      } else {
         double fl = function.apply(xl);
         double fr = function.apply(xr);

         for (int i = 0; i < maxIter; i++) {
            double xm = (xl + xr) / 2.0;
            double fm = function.apply(xm);
            if (Math.abs(fm) < tol || (xr - xl) / 2.0 < tol) {
               return new FsolveResult(xm, Math.abs(fm));
            }

            if (fl * fm < 0.0) {
               xr = xm;
            } else {
               xl = xm;
               fl = fm;
            }
         }

         return new FsolveResult((xl + xr) / 2.0, Math.abs(function.apply((xl + xr) / 2.0)));
      }
   }

   public static OneNumericResult bfsolve(
      Function<Double, Double> dfunc, double xl, double xr, double b_tol, double n_tol, double n_grad, int b_maxIter, int n_maxIter
   ) {
      FsolveResult result_b = bsolve(dfunc, b_tol, xl, xr, b_maxIter);
      if (Double.isNaN(result_b.value())) {
         return new OneNumericResult(0.0, "no solution");
      } else {
         FsolveResult result_n = fsolve(dfunc, n_tol, result_b.value(), n_grad, n_maxIter);
         return new OneNumericResult(result_n.value(), result_n.loss() > n_tol ? "fail to coverage" : "valid");
      }
   }

   public static OneNumericResult grad(
      DoubleFunction func, DoubleFunction projector, double f_tol, int maxIter, double x0, double tol, double alpha, double beta, double h
   ) {
      double x = x0;
      double v = 0.0;
      double prevGrad = Double.MAX_VALUE;
      double best_x = x0;
      double best_f = Double.MAX_VALUE;
      int iter = 0;

      while (iter < maxIter) {
         double fPlus = func.apply(x + h);
         double fMinus = func.apply(x - h);
         double f = func.apply(x);
         if (!Double.isNaN(fPlus) && !Double.isInfinite(fPlus) && !Double.isNaN(fMinus) && !Double.isInfinite(fMinus)) {
            double grad = (fPlus - fMinus) / (2.0 * h);
            if (!Double.isNaN(grad) && !Double.isInfinite(grad)) {
               v = beta * v - alpha * grad;
               double newX = projector.apply(x + v);
               if (!Double.isNaN(newX) && !Double.isInfinite(newX)) {
                  x = newX;
                  if (!(Math.abs(grad) < tol) && !(Math.abs(f - f_tol) < tol)) {
                     if (Math.abs(grad - prevGrad) < 1.0E-10 && iter > 10) {
                        return new OneNumericResult(newX, "no solution");
                     }

                     prevGrad = grad;
                     if (f < best_f) {
                        best_f = f;
                        best_x = newX;
                     }

                     iter++;
                     continue;
                  }

                  return new OneNumericResult(newX, "valid");
               }

               return new OneNumericResult(x, "solved but invalid solution");
            }

            return new OneNumericResult(x, "unsupported condition");
         }

         return new OneNumericResult(x, "solved but invalid solution");
      }

      return new OneNumericResult(best_x, "valid");
   }

   public static TwoNumericResult grad(
      DoubleBiFunction func,
      DoubleFunction22 projection,
      double f_tol,
      int maxIter,
      double x0,
      double y0,
      double tol,
      double alphaX,
      double alphaY,
      double beta,
      double h
   ) {
      double x = x0;
      double y = y0;
      double vx = 0.0;
      double vy = 0.0;
      double prevGradNorm = Double.MAX_VALUE;
      double best_x = x0;
      double best_y = y0;
      double best_grad = Double.MAX_VALUE;
      double best_f = Double.MAX_VALUE;
      int iter = 0;

      while (iter < maxIter) {
         double f = func.apply(x, y);
         double fPlusX = func.apply(x + h, y);
         double fMinusX = func.apply(x - h, y);
         if (!Double.isNaN(fPlusX) && !Double.isInfinite(fPlusX) && !Double.isNaN(fMinusX) && !Double.isInfinite(fMinusX)) {
            double gradX = (fPlusX - fMinusX) / (2.0 * h);
            double fPlusY = func.apply(x, y + h);
            double fMinusY = func.apply(x, y - h);
            if (!Double.isNaN(fPlusY) && !Double.isInfinite(fPlusY) && !Double.isNaN(fMinusY) && !Double.isInfinite(fMinusY)) {
               double gradY = (fPlusY - fMinusY) / (2.0 * h);
               if (!Double.isNaN(gradX) && !Double.isInfinite(gradX) && !Double.isNaN(gradY) && !Double.isInfinite(gradY)) {
                  vx = beta * vx - alphaX * gradX;
                  vy = beta * vy - alphaY * gradY;
                  double _new_x = x + vx;
                  double _new_y = y + vy;
                  double[] projected = projection.apply(_new_x, _new_y);
                  double newX = projected[0];
                  double newY = projected[1];
                  if (!Double.isNaN(newX) && !Double.isInfinite(newX) && !Double.isNaN(newY) && !Double.isInfinite(newY)) {
                     double dx = newX - x;
                     double dy = newY - y;
                     x = newX;
                     y = newY;
                     double gradNorm = Math.sqrt(gradX * gradX + gradY * gradY);
                     if (!(gradNorm < tol) && !(Math.abs(f - f_tol) < tol)) {
                        if (Math.abs(gradNorm - prevGradNorm) < 1.0E-10 && iter > 10) {
                           return new TwoNumericResult(newX, newY, "no solution");
                        }

                        prevGradNorm = gradNorm;
                        if (f < best_f) {
                           best_x = newX;
                           best_y = newY;
                           best_f = f;
                        }

                        iter++;
                        continue;
                     }

                     return new TwoNumericResult(newX, newY, "valid");
                  }

                  return new TwoNumericResult(x, y, "solved but invalid solution");
               }

               return new TwoNumericResult(x, y, "unsupported condition");
            }

            return new TwoNumericResult(x, y, "solved but invalid solution");
         }

         return new TwoNumericResult(x, y, "solved but invalid solution");
      }

      return new TwoNumericResult(best_x, best_y, "valid");
   }

   public static TwoNumericResult levenbergMarquardt(
      DoubleFunction2N func, DoubleFunction22 projector, double f_tol, int maxIter, double x0, double y0, double tol, double lambda, double h
   ) {
      double x = x0;
      double y = y0;
      double[] r = func.apply(x0, y0);
      int m = r.length;
      double loss = 0.0;

      for (double v : r) {
         loss += v * v;
      }

      double currentLambda = lambda;

      label72:
      for (int iter = 0; iter < maxIter; iter++) {
         if (loss < f_tol) {
            return new TwoNumericResult(x, y, "valid");
         }

         double[] r_xp = func.apply(x + h, y);
         double[] r_xm = func.apply(x - h, y);
         double[] r_yp = func.apply(x, y + h);
         double[] r_ym = func.apply(x, y - h);
         if (r_xp == null || r_xm == null || r_yp == null || r_ym == null) {
            return new TwoNumericResult(x, y, "solved but invalid solution");
         }

         double j0_0 = 0.0;
         double j0_1 = 0.0;
         double j1_1 = 0.0;
         double g0 = 0.0;
         double g1 = 0.0;

         for (int k = 0; k < m; k++) {
            double j_xk = (r_xp[k] - r_xm[k]) / (2.0 * h);
            double j_yk = (r_yp[k] - r_ym[k]) / (2.0 * h);
            double val = r[k];
            j0_0 += j_xk * j_xk;
            j0_1 += j_xk * j_yk;
            j1_1 += j_yk * j_yk;
            g0 += j_xk * val;
            g1 += j_yk * val;
         }

         boolean improved = false;

         for (int k = 0; k < 10; k++) {
            double a = j0_0 + currentLambda;
            double d = j1_1 + currentLambda;
            double det = a * d - j0_1 * j0_1;
            if (Math.abs(det) < 1.0E-12) {
               currentLambda *= 10.0;
            } else {
               double invDet = 1.0 / det;
               double dx = -invDet * (d * g0 - j0_1 * g1);
               double dy = -invDet * (-j0_1 * g0 + a * g1);
               double[] proj = projector.apply(x + dx, y + dy);
               double x_new = proj[0];
               double y_new = proj[1];
               double[] r_new = func.apply(x_new, y_new);
               double loss_new = 0.0;

               for (double v : r_new) {
                  loss_new += v * v;
               }

               if (loss_new < loss) {
                  x = x_new;
                  y = y_new;
                  loss = loss_new;
                  r = r_new;
                  currentLambda = Math.max(1.0E-7, currentLambda / 10.0);
                  improved = true;
                  if (!improved) {
                     return new TwoNumericResult(x_new, y_new, "valid");
                  }
                  continue label72;
               }

               currentLambda *= 10.0;
            }
         }
         break;
      }

      return new TwoNumericResult(x, y, "valid");
   }

   public static ThreeNumericResult levenbergMarquardt(
      DoubleFunction3N func, DoubleFunction33 projector, double f_tol, int maxIter, double x0, double y0, double z0, double tol, double lambda, double h
   ) {
      double x = x0;
      double y = y0;
      double z = z0;
      double[] r = func.apply(x0, y0, z0);
      int m = r.length;
      double loss = 0.0;

      for (double v : r) {
         loss += v * v;
      }

      double currentLambda = lambda;
      Matrix3d JtJ = new Matrix3d();
      double[] Jtr = new double[3];

      label78:
      for (int iter = 0; iter < maxIter; iter++) {
         if (loss < f_tol) {
            return new ThreeNumericResult(x, y, z, "valid");
         }

         double[] r_xp = func.apply(x + h, y, z);
         double[] r_xm = func.apply(x - h, y, z);
         double[] r_yp = func.apply(x, y + h, z);
         double[] r_ym = func.apply(x, y - h, z);
         double[] r_zp = func.apply(x, y, z + h);
         double[] r_zm = func.apply(x, y, z - h);
         if (r_xp == null || r_xm == null || r_yp == null || r_ym == null || r_zp == null || r_zm == null) {
            return new ThreeNumericResult(x, y, z, "solved but invalid solution");
         }

         JtJ.zero();
         Jtr[0] = 0.0;
         Jtr[1] = 0.0;
         Jtr[2] = 0.0;

         for (int k = 0; k < m; k++) {
            double j_xk = (r_xp[k] - r_xm[k]) / (2.0 * h);
            double j_yk = (r_yp[k] - r_ym[k]) / (2.0 * h);
            double j_zk = (r_zp[k] - r_zm[k]) / (2.0 * h);
            double val = r[k];
            JtJ.m00 += j_xk * j_xk;
            JtJ.m01 += j_xk * j_yk;
            JtJ.m02 += j_xk * j_zk;
            JtJ.m11 += j_yk * j_yk;
            JtJ.m12 += j_yk * j_zk;
            JtJ.m22 += j_zk * j_zk;
            Jtr[0] += j_xk * val;
            Jtr[1] += j_yk * val;
            Jtr[2] += j_zk * val;
         }

         JtJ.m10 = JtJ.m01;
         JtJ.m20 = JtJ.m02;
         JtJ.m21 = JtJ.m12;
         boolean improved = false;

         for (int k = 0; k < 10; k++) {
            Matrix3d H_damp = new Matrix3d(JtJ);
            H_damp.m00 += currentLambda;
            H_damp.m11 += currentLambda;
            H_damp.m22 += currentLambda;
            double det = H_damp.determinant();
            if (Math.abs(det) < 1.0E-12) {
               currentLambda *= 10.0;
            } else {
               Matrix3d H_inv = H_damp.invert();
               double dx = -(H_inv.m00 * Jtr[0] + H_inv.m01 * Jtr[1] + H_inv.m02 * Jtr[2]);
               double dy = -(H_inv.m10 * Jtr[0] + H_inv.m11 * Jtr[1] + H_inv.m12 * Jtr[2]);
               double dz = -(H_inv.m20 * Jtr[0] + H_inv.m21 * Jtr[1] + H_inv.m22 * Jtr[2]);
               double[] proj = projector.apply(x + dx, y + dy, z + dz);
               double x_new = proj[0];
               double y_new = proj[1];
               double z_new = proj[2];
               double[] r_new = func.apply(x_new, y_new, z_new);
               double loss_new = 0.0;

               for (double v : r_new) {
                  loss_new += v * v;
               }

               if (loss_new < loss) {
                  x = x_new;
                  y = y_new;
                  z = z_new;
                  loss = loss_new;
                  r = r_new;
                  currentLambda = Math.max(1.0E-7, currentLambda / 10.0);
                  improved = true;
                  if (!improved) {
                     return new ThreeNumericResult(x_new, y_new, z_new, "valid");
                  }
                  continue label78;
               }

               currentLambda *= 10.0;
            }
         }
         break;
      }

      return new ThreeNumericResult(x, y, z, "valid");
   }

   public static OneNumericResult levenbergMarquardt(
      DoubleFunction1N func, DoubleFunction projector, double f_tol, int maxIter, double x0, double tol, double lambda, double h
   ) {
      double x = x0;
      double[] r = func.apply(x0);
      int m = r.length;
      double loss = 0.0;

      for (double v : r) {
         loss += v * v;
      }

      double currentLambda = lambda;

      label66:
      for (int iter = 0; iter < maxIter; iter++) {
         if (loss < f_tol) {
            return new OneNumericResult(x, "valid");
         }

         double[] r_xp = func.apply(x + h);
         double[] r_xm = func.apply(x - h);
         if (r_xp == null || r_xm == null) {
            return new OneNumericResult(x, "solved but invalid solution");
         }

         double JtJ = 0.0;
         double Jtr = 0.0;

         for (int k = 0; k < m; k++) {
            double j_xk = (r_xp[k] - r_xm[k]) / (2.0 * h);
            double val = r[k];
            JtJ += j_xk * j_xk;
            Jtr += j_xk * val;
         }

         boolean improved = false;

         for (int k = 0; k < 10; k++) {
            double H_damp = JtJ + currentLambda;
            if (Math.abs(H_damp) < 1.0E-12) {
               currentLambda *= 10.0;
            } else {
               double dx = -Jtr / H_damp;
               double x_new = projector.apply(x + dx);
               double[] r_new = func.apply(x_new);
               double loss_new = 0.0;

               for (double v : r_new) {
                  loss_new += v * v;
               }

               if (loss_new < loss) {
                  x = x_new;
                  loss = loss_new;
                  r = r_new;
                  currentLambda = Math.max(1.0E-7, currentLambda / 10.0);
                  improved = true;
                  if (!improved) {
                     return new OneNumericResult(x_new, "valid");
                  }
                  continue label66;
               }

               currentLambda *= 10.0;
            }
         }
         break;
      }

      return new OneNumericResult(x, "valid");
   }
}
