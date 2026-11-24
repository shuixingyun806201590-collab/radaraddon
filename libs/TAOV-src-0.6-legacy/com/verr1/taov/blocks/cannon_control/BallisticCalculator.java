package com.verr1.taov.blocks.cannon_control;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public class BallisticCalculator {
   private static double cannonPoly(double[] C0, double[] C1, double diff, double w) {
      return C0[0] * Math.pow(w, 4.0)
         + (C0[1] + diff * C1[1] / 5.0) * Math.pow(w, 3.0)
         + (C0[2] + diff * C1[2] / 5.0) * Math.pow(w, 2.0)
         + (C0[3] + diff * C1[3] / 5.0) * w
         + C0[4]
         + diff * C1[4] / 5.0;
   }

   private static double timeReference(double w, double theta, double cd, double g, double n) {
      double cdt = cd / 0.05;
      return Math.log(1.0 - (w - 5.0 * Math.cos(theta)) / (2.0 * g / cdt * n * Math.cos(theta))) / -cdt;
   }

   public static double[] flat(
      double posx,
      double posz,
      double posy,
      double xtgt,
      double ztgt,
      double ytgt,
      double[] C0,
      double[] C1,
      double minf,
      double maxf,
      double selfVelocityX,
      double selfVelocityZ,
      double vxtgt,
      double vztgt
   ) {
      double w = Math.sqrt(Math.pow(posx - xtgt, 2.0) + Math.pow(posz - ztgt, 2.0));
      double hdiff = ytgt - posy;
      double tShell = timeReference(w, 0.0, 0.01, 20.0, 4.0);
      double yaw = Math.atan2(-(xtgt - posx + vxtgt * tShell), ztgt - posz + vztgt * tShell);
      yaw = yaw * 180.0 / Math.PI;
      if (yaw < -180.0) {
         yaw += 360.0;
      } else if (yaw > 180.0) {
         yaw -= 360.0;
      }

      double pitch;
      if (w <= minf) {
         pitch = w * cannonPoly(C0, C1, 0.0, minf) / minf * (30.0 / (Math.abs(hdiff) + 30.0)) + Math.atan2(hdiff, w) * 180.0 / Math.PI;
      } else if (w > minf && w < maxf) {
         pitch = cannonPoly(C0, C1, hdiff, w);
      } else {
         pitch = cannonPoly(C0, C1, hdiff, maxf);
      }

      return new double[]{pitch, yaw, w};
   }

   public static double[] flatSecant(
      double posx,
      double posz,
      double posy,
      double xtgt,
      double ztgt,
      double ytgt,
      double lastPitch,
      Vector3dc selfVelocity,
      double selfOmega,
      double vxtgt,
      double vztgt,
      double vytgt,
      double g,
      double n,
      double cd
   ) {
      double w = Math.sqrt(Math.pow(posx - xtgt, 2.0) + Math.pow(posz - ztgt, 2.0));
      double v = 40.0 * n;
      lastPitch = lastPitch * Math.PI / 180.0;
      double tShell = timeReference(w, lastPitch, 1.0 - cd, 400.0 * g, n);
      double yaw = Math.atan2(-(xtgt - posx + vxtgt * tShell), ztgt - posz + vztgt * tShell);
      double cosPitch = Math.cos(lastPitch);
      double dy = ytgt - posy;
      Vector3dc initVel = new Vector3d(v * cosPitch * Math.cos(yaw), v * Math.sin(lastPitch), v * cosPitch * Math.sin(yaw)).add(selfVelocity);
      double pitch;
      if (w < 30.0 * n) {
         pitch = w
               * solveThetaBySecant(w, 0.0, 0.05, Math.PI / 6, 0.05, 5, g, initVel.length(), cd, lastPitch)
               / 30.0
               * n
               * (30.0 / (Math.abs(dy) + 30.0))
               * Math.PI
               / 180.0
            + Math.atan2(dy, w);
      } else {
         pitch = solveThetaBySecant(w, ytgt - posy, 0.05, Math.PI / 6, 0.05, 5, g, initVel.length(), cd, lastPitch);
      }

      yaw = (yaw - selfOmega * 0.0) * 180.0 / Math.PI;
      if (yaw < -180.0) {
         yaw += 360.0;
      } else if (yaw > 180.0) {
         yaw -= 360.0;
      }

      pitch = pitch * 180.0 / Math.PI;
      if (pitch < -180.0) {
         pitch += 360.0;
      } else if (pitch > 180.0) {
         pitch -= 360.0;
      }

      return new double[]{pitch, yaw, w};
   }

   public static double[] torp(
      double posx,
      double posz,
      double posy,
      double xtgt,
      double ztgt,
      double ytgt,
      double torpedoSpeed,
      double selfVelocityX,
      double selfVelocityZ,
      double selfOmega,
      double vxtgt,
      double vztgt
   ) {
      double w = Math.sqrt(Math.pow(posx - xtgt, 2.0) + Math.pow(posz - ztgt, 2.0));
      double tShell = w / torpedoSpeed;
      double yaw = Math.atan2(-(xtgt - posx + (vxtgt + selfVelocityX) * tShell), ztgt - posz + (vztgt + selfVelocityZ) * tShell) - selfOmega * 0.0;
      yaw = yaw * 180.0 / Math.PI;
      if (yaw < -180.0) {
         yaw += 360.0;
      } else if (yaw > 180.0) {
         yaw -= 360.0;
      }

      double pitch = 0.0;
      return new double[]{pitch, yaw, w};
   }

   public static double[] drop(
      double posx,
      double posz,
      double posy,
      double xtgt,
      double ztgt,
      double ytgt,
      double[] C0d,
      double[] C1d,
      double[] C0f,
      double[] C1f,
      double minf,
      double maxf,
      double mind,
      double maxd,
      double selfVelocity,
      double vxtgt,
      double vztgt
   ) {
      double w = Math.sqrt(Math.pow(posx - xtgt, 2.0) + Math.pow(posz - ztgt, 2.0));
      double hdiff = ytgt - posy;
      double tShell = Math.pow(w, 1.15) / 160.0;
      double yaw = Math.atan2(-(xtgt - posx + vxtgt * tShell), ztgt - posz + vztgt * tShell);
      yaw = yaw * 180.0 / Math.PI;
      if (yaw < -180.0) {
         yaw += 360.0;
      } else if (yaw > 180.0) {
         yaw -= 360.0;
      }

      double pitch;
      if (w <= minf) {
         pitch = w * cannonPoly(C0f, C1f, 0.0, minf) / minf + Math.atan2(hdiff, w) * 180.0 / Math.PI;
      } else if (w > minf && w < mind) {
         pitch = cannonPoly(C0f, C1f, hdiff, w);
      } else if (w >= mind && w < maxd) {
         pitch = cannonPoly(C0d, C1d, hdiff, w);
      } else {
         pitch = cannonPoly(C0d, C1d, hdiff, maxd);
      }

      return new double[]{pitch, yaw, w};
   }

   public static double cannonFunction(double theta, double dy, double w, double g, double v, double cd) {
      g = 400.0 * g;
      double cdT = (1.0 - cd) / 0.05;
      double c = Math.cos(theta);
      if (Math.abs(c) < 1.0E-12) {
         return Math.copySign(1.0E12, Math.tan(theta));
      } else {
         double term1 = g / cdT / v / c + Math.tan(theta);
         term1 *= w;
         double denom = 1.0 / cdT * v;
         double inner = 1.0 - (w / c - 5.0) / denom;
         if (inner <= 0.0) {
            return Math.copySign(1.0E12, -1.0);
         } else {
            double term2 = g / (cdT * cdT) * Math.log(inner);
            double term3 = -(g / cdT) * 5.0 / v;
            double term4 = 2.0;
            return term1 + term2 + term3 + term4 - dy;
         }
      }
   }

   public static double solveThetaBySecant(
      double w, double dy, double theta0, double theta1, double tol, int maxIter, double g, double v, double cd, double lastPitch
   ) {
      double f0 = cannonFunction(theta0, dy, w, g, v, cd);
      double f1 = cannonFunction(theta1, dy, w, g, v, cd);
      if (Math.abs(f0) < 1.0E-10) {
         return theta0;
      } else if (Math.abs(f1) < 1.0E-10) {
         return theta1;
      } else {
         double t0 = theta0;
         double t1 = theta1;

         for (int iter = 0; iter < maxIter; iter++) {
            double denom = f1 - f0;
            if (Math.abs(denom) < 1.0E-18) {
               t1 += 1.0E-6;
               f1 = cannonFunction(t1, dy, w, g, v, cd);
               denom = f1 - f0;
               if (Math.abs(denom) < 1.0E-18) {
                  return lastPitch;
               }
            }

            double t2 = t1 - f1 * (t1 - t0) / denom;
            if (!(t2 > 0.0) || !(t2 < Math.PI / 2)) {
               t2 = Math.max(1.0E-6, Math.min(1.5707953267948966, t2));
            }

            double f2 = cannonFunction(t2, dy, w, g, v, cd);
            if (Math.abs(t2 - t1) < tol || Math.abs(f2) < 1.0E-9) {
               return t2;
            }

            t0 = t1;
            f0 = f1;
            t1 = t2;
            f1 = f2;
         }

         return lastPitch;
      }
   }
}
