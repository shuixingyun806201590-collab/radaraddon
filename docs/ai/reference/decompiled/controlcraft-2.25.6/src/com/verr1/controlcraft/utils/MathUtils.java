package com.verr1.controlcraft.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3ic;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;

public class MathUtils {
   public static final double EXP_1 = Math.exp(1.0);
   public static final double eps = 1.0E-10;

   public static double volume(AABBic aabBic) {
      return (double)((aabBic.maxX() - aabBic.minX()) * (aabBic.maxY() - aabBic.minY()) * (aabBic.maxZ() - aabBic.minZ()));
   }

   public static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }

   public static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
   }

   public static double clamp(double value, double max) {
      max = Math.abs(max);
      return clamp(value, -max, max);
   }

   public static double lerp(double factor, double min, double max) {
      return min + factor * (max - min);
   }

   public static double reverseLerp(double start, double end, double val) {
      return start == end ? 0.0 : (val - start) / (end - start);
   }

   public static double safeDiv(double x, double y) {
      if (Math.abs(y) < 1.0E-10 && Math.abs(x) < 1.0E-10) {
         return 0.0;
      } else if (Math.abs(y) < 1.0E-10) {
         return x > 0.0 ? 1.0E20 : -1.0E20;
      } else {
         return x / y;
      }
   }

   public static double safeAsin(double x) {
      if (Math.abs(x) > 1.0) {
         return x > 0.0 ? Math.PI / 2 : -Math.PI / 2;
      } else {
         return Math.asin(x);
      }
   }

   public static double safeAcos(double x) {
      if (Math.abs(x) > 1.0) {
         return x > 0.0 ? 0.0 : Math.PI;
      } else {
         return Math.acos(x);
      }
   }

   public static double clamp1(double x) {
      return Math.atan(x) / Math.PI * 0.5;
   }

   public static Vector3d abs(Vector3dc v) {
      return new Vector3d(Math.abs(v.x()), Math.abs(v.y()), Math.abs(v.z()));
   }

   public static Vector3d clamp(Vector3dc value, double max) {
      double x = clamp(value.x(), max);
      double y = clamp(value.y(), max);
      double z = clamp(value.z(), max);
      return new Vector3d(x, y, z);
   }

   public static double clampHalf(double x, double max) {
      return Math.min(max, Math.max(0.0, x));
   }

   public static double relu(double x) {
      return Math.max(0.0, x);
   }

   public static int max(Integer... ints) {
      int max = Integer.MIN_VALUE;
      Integer[] var2 = ints;
      int var3 = ints.length;

      for (int var4 = 0; var4 < var3; var4++) {
         int i = var2[var4];
         max = Math.max(max, i);
      }

      return max;
   }

   public static double radErrFix(double err) {
      if (err > Math.PI) {
         return err - (Math.PI * 2);
      } else {
         return err < -Math.PI ? err + (Math.PI * 2) : err;
      }
   }

   public static float angleReset(float angle) {
      while (angle > 180.0F) {
         angle -= 360.0F;
      }

      while (angle < -180.0F) {
         angle += 360.0F;
      }

      return angle;
   }

   public static double angleReset(double angle) {
      angle %= 360.0;
      if (angle > 180.0) {
         angle -= 360.0;
      } else if (angle < -180.0) {
         angle += 360.0;
      }

      return angle;
   }

   public static double radianReset(double radian) {
      radian %= Math.PI * 2;
      if (radian > Math.PI) {
         radian -= Math.PI * 2;
      } else if (radian < -Math.PI) {
         radian += Math.PI * 2;
      }

      return radian;
   }

   public static double toControlCraftAngular(double createSpeed) {
      return createSpeed / 60.0 * 2.0 * Math.PI;
   }

   public static double toCreateAngular(double controlcraftSpeed) {
      return controlcraftSpeed * 60.0 / (Math.PI * 2);
   }

   public static double toControlCraftLinear(double createSpeed) {
      return (double)(Mth.m_14036_((float)createSpeed / 512.0F, -0.49F, 0.49F) * 20.0F);
   }

   public static double toCreateLinear(double controlcraftSpeed) {
      return (double)(512.0F * (float)Mth.m_14008_(controlcraftSpeed / 20.0, -0.49F, 0.49F));
   }

   public static AABBd coverOf(List<Vector3dc> points) {
      double minX = Double.POSITIVE_INFINITY;
      double minY = Double.POSITIVE_INFINITY;
      double minZ = Double.POSITIVE_INFINITY;
      double maxX = Double.NEGATIVE_INFINITY;
      double maxY = Double.NEGATIVE_INFINITY;
      double maxZ = Double.NEGATIVE_INFINITY;

      for (Vector3dc point : points) {
         minX = Math.min(minX, point.x());
         minY = Math.min(minY, point.y());
         minZ = Math.min(minZ, point.z());
         maxX = Math.max(maxX, point.x());
         maxY = Math.max(maxY, point.y());
         maxZ = Math.max(maxZ, point.z());
      }

      return new AABBd(minX, minY, minZ, maxX, maxY, maxZ);
   }

   public static AABBi offset(AABBic aabb, Vector3ic offset) {
      return new AABBi(
         aabb.minX() + offset.x(),
         aabb.minY() + offset.y(),
         aabb.minZ() + offset.z(),
         aabb.maxX() + offset.x(),
         aabb.maxY() + offset.y(),
         aabb.maxZ() + offset.z()
      );
   }

   public static double clampDigit(double value, int digits) {
      return (double)Math.round(value * Math.pow(10.0, (double)digits)) / Math.pow(10.0, (double)digits);
   }

   public static AABBd centerWithRadius(Vector3dc center, double r) {
      return new AABBd(center.x() - r, center.y() - r, center.z() - r, center.x() + r, center.y() + r, center.z() + r);
   }

   public static ArrayList<Vector3dc> pointOf(AABBdc aabBdc) {
      return new ArrayList<>(
         List.of(
            new Vector3d(aabBdc.minX(), aabBdc.minY(), aabBdc.minZ()),
            new Vector3d(aabBdc.maxX(), aabBdc.minY(), aabBdc.minZ()),
            new Vector3d(aabBdc.minX(), aabBdc.maxY(), aabBdc.minZ()),
            new Vector3d(aabBdc.maxX(), aabBdc.maxY(), aabBdc.minZ()),
            new Vector3d(aabBdc.minX(), aabBdc.minY(), aabBdc.maxZ()),
            new Vector3d(aabBdc.maxX(), aabBdc.minY(), aabBdc.maxZ()),
            new Vector3d(aabBdc.minX(), aabBdc.maxY(), aabBdc.maxZ()),
            new Vector3d(aabBdc.maxX(), aabBdc.maxY(), aabBdc.maxZ())
         )
      );
   }

   public static Vector3d tangent(Vector3dc v, Vector3dc proj) {
      return v.sub(proj.normalize(v.dot(proj) / proj.length(), new Vector3d()), new Vector3d());
   }

   public static Vector3d safeNormalize(Vector3dc hvt) {
      double length = hvt.length();
      return length < 1.0E-9 ? new Vector3d(0.0, 0.0, 0.0) : new Vector3d(hvt.x() / length, hvt.y() / length, hvt.z() / length);
   }

   public static Vector3d nonNan(Vector3dc v) {
      return !Double.isNaN(v.x()) && !Double.isNaN(v.y()) && !Double.isNaN(v.z()) ? new Vector3d(v) : new Vector3d(0.0, 0.0, 0.0);
   }

   public static Quaterniond nonNan(Quaterniondc v) {
      return !Double.isNaN(v.x()) && !Double.isNaN(v.y()) && !Double.isNaN(v.z()) && !Double.isNaN(v.z())
         ? new Quaterniond(v)
         : new Quaterniond(0.0, 0.0, 0.0, 1.0);
   }

   public static Vector3d safeNormalize(Vector3dc hvt, Vector3dc orElse) {
      double length = hvt.length();
      return length < 1.0E-9 ? new Vector3d(orElse) : new Vector3d(hvt.x() / length, hvt.y() / length, hvt.z() / length);
   }
}
