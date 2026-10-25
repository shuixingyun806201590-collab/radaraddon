package com.verr1.taov.experimental_ai.util;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class VecMath {
   private VecMath() {
   }

   @NotNull
   public static Vector3d normalizeOrDefault(Vector3dc value, Vector3dc fallback) {
      Vector3d out = value == null ? new Vector3d() : new Vector3d(value);
      if (out.lengthSquared() < 1.0E-8 && fallback != null) {
         out.set(fallback);
      }

      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   public static double horizontalDistance(Vector3dc v0, Vector3dc v1) {
      return new Vector3d(v0).sub(v1).setComponent(1, 0.0).length();
   }

   @NotNull
   public static Vector3d horizontalizeOrDefault(Vector3dc value, Vector3dc fallback) {
      Vector3d out = value == null ? new Vector3d() : new Vector3d(value.x(), 0.0, value.z());
      if (out.lengthSquared() < 1.0E-8 && fallback != null) {
         out.set(fallback.x(), 0.0, fallback.z());
      }

      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   @NotNull
   public static Vector3d blend(Vector3dc from, Vector3dc to, double blend) {
      double clamped = clamp01(blend);
      Vector3d out = new Vector3d(from).mul(1.0 - clamped).add(new Vector3d(to).mul(clamped));
      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   @NotNull
   public static Vector3d rotateAlign(Vector3dc src, Vector3dc dst, double maxAngleRad) {
      Vector3d srcNorm = normalizeOrDefault(src, new Vector3d(0.0, 0.0, 1.0));
      Vector3d dstNorm = normalizeOrDefault(dst, srcNorm);
      double angle = srcNorm.angle(dstNorm);
      if (angle < 1.0E-8) {
         return srcNorm;
      } else {
         Vector3d axis = dstNorm.cross(srcNorm, new Vector3d());
         Vector3d axisNorm = normalizeOrDefault(axis, new Vector3d(0.0, 1.0, 0.0));
         double delta = Math.min(Math.abs(maxAngleRad), angle);
         Vector3d rotated = srcNorm.rotateAxis(-delta, axisNorm.x(), axisNorm.y(), axisNorm.z(), new Vector3d());
         return normalizeOrDefault(rotated, dstNorm);
      }
   }

   @NotNull
   public static Vector3d rotateAlignSigned(Vector3dc src, Vector3dc dst, Vector3dc axis, double signedMaxAngleRad) {
      Vector3d srcNorm = normalizeOrDefault(src, new Vector3d(0.0, 0.0, 1.0));
      Vector3d dstNorm = normalizeOrDefault(dst, srcNorm);
      double angle = srcNorm.angle(dstNorm);
      if (!(angle < 1.0E-8) && !(Math.abs(signedMaxAngleRad) < 1.0E-8)) {
         Vector3d axisNorm = normalizeOrDefault(axis, dstNorm.cross(srcNorm, new Vector3d()));
         double delta = Math.min(Math.abs(signedMaxAngleRad), angle) * Math.signum(signedMaxAngleRad);
         Vector3d rotated = srcNorm.rotateAxis(delta, axisNorm.x(), axisNorm.y(), axisNorm.z(), new Vector3d());
         return normalizeOrDefault(rotated, dstNorm);
      } else {
         return srcNorm;
      }
   }

   @NotNull
   public static Vector3d projection(Vector3dc value, Vector3dc onto) {
      double lengthSquared = onto.lengthSquared();
      if (lengthSquared < 1.0E-8) {
         return new Vector3d();
      } else {
         double scale = value.dot(onto) / lengthSquared;
         return new Vector3d(onto).mul(scale);
      }
   }

   public static double yawOf(Vector3dc direction) {
      return Math.atan2(direction.x(), direction.z());
   }

   public static double pitchOf(Vector3dc direction) {
      double horizontal = Math.sqrt(direction.x() * direction.x() + direction.z() * direction.z());
      return Math.atan2(direction.y(), horizontal);
   }

   @NotNull
   public static Vector3d fromYawPitch(double yawRad, double pitchRad) {
      double cosPitch = Math.cos(pitchRad);
      return new Vector3d(cosPitch * Math.sin(yawRad), Math.sin(pitchRad), cosPitch * Math.cos(yawRad));
   }

   public static double horizontalDot(Vector3dc a, Vector3dc b) {
      Vector3d aa = horizontalizeOrDefault(a, new Vector3d(0.0, 0.0, 1.0));
      Vector3d bb = horizontalizeOrDefault(b, new Vector3d(0.0, 0.0, 1.0));
      return aa.dot(bb);
   }

   public static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }

   public static double clamp01(double value) {
      return clamp(value, 0.0, 1.0);
   }

   public static double lerp(double factor, double from, double to) {
      return from + (to - from) * factor;
   }

   public static double reverseLerp(double start, double end, double value) {
      double delta = end - start;
      return Math.abs(delta) < 1.0E-8 ? 0.0 : (value - start) / delta;
   }
}
