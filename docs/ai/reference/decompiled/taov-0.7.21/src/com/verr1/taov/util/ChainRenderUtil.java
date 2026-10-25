package com.verr1.taov.util;

import com.verr1.taov.foundation.client.renderer.IBulletChainRenderer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ChainRenderUtil {
   public static List<IBulletChainRenderer.PositionRotation> calculateBezierWithRotation(
      Vector3dc startPos, Vector3dc startDir, Vector3dc control1, Vector3dc control2, Vector3dc endPos, Vector3dc endDir, int segments
   ) {
      List<IBulletChainRenderer.PositionRotation> result = new ArrayList<>();
      Vector3d startNormal = new Vector3d(startDir);
      Vector3d endNormal = new Vector3d(endDir);

      for (int i = 0; i <= segments; i++) {
         float t = (float)i / (float)segments;
         Vector3d position = calculatePoint(startPos, control1, control2, endPos, t);
         Vector3d tangent = calculateTangent(startPos, control1, control2, endPos, t);
         Vector3d normal = interpolateNormal(startNormal, endNormal, t);
         normal = orthogonalizeNormal(normal, tangent);
         result.add(new IBulletChainRenderer.PositionRotation(new Vector3d(tangent), new Vector3d(normal), new Vector3d(position)));
      }

      return result;
   }

   private static Vector3d calculatePoint(Vector3dc p0, Vector3dc p1, Vector3dc p2, Vector3dc p3, float t) {
      double u = 1.0 - (double)t;
      double tt = (double)(t * t);
      double uu = u * u;
      double uuu = uu * u;
      double ttt = tt * (double)t;
      double x = uuu * p0.x() + 3.0 * uu * (double)t * p1.x() + 3.0 * u * tt * p2.x() + ttt * p3.x();
      double y = uuu * p0.y() + 3.0 * uu * (double)t * p1.y() + 3.0 * u * tt * p2.y() + ttt * p3.y();
      double z = uuu * p0.z() + 3.0 * uu * (double)t * p1.z() + 3.0 * u * tt * p2.z() + ttt * p3.z();
      return new Vector3d(x, y, z);
   }

   private static Vector3d calculateTangent(Vector3dc p0, Vector3dc p1, Vector3dc p2, Vector3dc p3, float t) {
      double u = 1.0 - (double)t;
      double dx = 3.0 * u * u * (p1.x() - p0.x()) + 6.0 * u * (double)t * (p2.x() - p1.x()) + 3.0 * (double)t * (double)t * (p3.x() - p2.x());
      double dy = 3.0 * u * u * (p1.y() - p0.y()) + 6.0 * u * (double)t * (p2.y() - p1.y()) + 3.0 * (double)t * (double)t * (p3.y() - p2.y());
      double dz = 3.0 * u * u * (p1.z() - p0.z()) + 6.0 * u * (double)t * (p2.z() - p1.z()) + 3.0 * (double)t * (double)t * (p3.z() - p2.z());
      Vector3d tangent = new Vector3d(dx, dy, dz);
      return tangent.length() < 1.0E-4 ? new Vector3d(1.0, 0.0, 0.0) : tangent.normalize();
   }

   private static Vector3d calculateNormal(Vector3dc direction) {
      Vector3d dir = new Vector3d(direction.x(), direction.y(), direction.z()).normalize();
      Vector3d up = new Vector3d(0.0, 1.0, 0.0);
      if (Math.abs(dir.dot(up)) > 0.99) {
         up = new Vector3d(0.0, 0.0, 1.0);
      }

      Vector3d normal = new Vector3d();
      double dot = up.dot(dir);
      normal.set(up).fma(-dot, dir).normalize();
      return normal;
   }

   private static Vector3d interpolateNormal(Vector3d startNormal, Vector3d endNormal, float t) {
      return new Vector3d(startNormal).lerp(endNormal, (double)t).normalize();
   }

   private static Vector3d orthogonalizeNormal(Vector3d normal, Vector3d tangent) {
      double dot = normal.dot(tangent);
      Vector3d result = new Vector3d(normal).fma(-dot, tangent).normalize();
      if (result.length() < 1.0E-4) {
         Vector3d arbitrary;
         if (Math.abs(tangent.y()) < 0.99) {
            arbitrary = new Vector3d(0.0, 1.0, 0.0);
         } else {
            arbitrary = new Vector3d(1.0, 0.0, 0.0);
         }

         dot = arbitrary.dot(tangent);
         result.set(arbitrary).fma(-dot, tangent).normalize();
      }

      return result;
   }

   public static List<IBulletChainRenderer.PositionRotation> calculateBezierWithFrenetFrame(
      Vector3dc startPos, Vector3dc startDir, Vector3dc control1, Vector3dc control2, Vector3dc endPos, Vector3dc endDir, int segments
   ) {
      List<IBulletChainRenderer.PositionRotation> result = new ArrayList<>();
      Vector3d startNormal = new Vector3d(startDir.x(), startDir.y(), startDir.z()).normalize();
      Vector3d startTangent = calculateNormal(startNormal);
      Vector3d startBinormal = new Vector3d();
      startTangent.cross(startNormal, startBinormal).normalize();
      Vector3d prevNormal = new Vector3d(startNormal);
      Vector3d prevBinormal = new Vector3d(startBinormal);
      Vector3d prevTangent = new Vector3d(startTangent);

      for (int i = 0; i <= segments; i++) {
         float t = (float)i / (float)segments;
         Vector3d position = calculatePoint(startPos, control1, control2, endPos, t);
         Vector3d tangent = calculateTangent(startPos, control1, control2, endPos, t);
         Vector3d normal;
         Vector3d binormal;
         if (i == 0) {
            normal = new Vector3d(startNormal);
            binormal = new Vector3d(startBinormal);
         } else {
            Vector3d rotationAxis = new Vector3d();
            prevTangent.cross(tangent, rotationAxis);
            if (rotationAxis.length() > 1.0E-4) {
               rotationAxis.normalize();
               double cosAngle = prevTangent.dot(tangent);
               cosAngle = Math.max(-1.0, Math.min(1.0, cosAngle));
               double angle = Math.acos(cosAngle);
               Vector3d normalx = rotateVector(prevNormal, rotationAxis, angle);
               Vector3d binormalx = rotateVector(prevBinormal, rotationAxis, angle);
               binormal = new Vector3d();
               tangent.cross(normalx, binormal).normalize();
               normal = new Vector3d();
               binormal.cross(tangent, normal).normalize();
            } else {
               normal = new Vector3d(prevNormal);
               binormal = new Vector3d(prevBinormal);
            }
         }

         prevTangent = new Vector3d(tangent);
         prevNormal = new Vector3d(normal);
         prevBinormal = new Vector3d(binormal);
         result.add(new IBulletChainRenderer.PositionRotation(new Vector3d(tangent), new Vector3d(normal), new Vector3d(position)));
      }

      if (segments > 0) {
         IBulletChainRenderer.PositionRotation last = result.get(result.size() - 1);
         Vector3d targetDir = new Vector3d(endDir.x(), endDir.y(), endDir.z()).normalize();
         Vector3d currentDir = new Vector3d(last.direction());
         Vector3d rotationAxis = new Vector3d();
         currentDir.cross(targetDir, rotationAxis);
         if (rotationAxis.length() > 1.0E-4) {
            rotationAxis.normalize();
            double cosAngle = currentDir.dot(targetDir);
            cosAngle = Math.max(-1.0, Math.min(1.0, cosAngle));
            double angle = Math.acos(cosAngle);
            int blendFrames = Math.min(5, segments / 4);

            for (int i = result.size() - blendFrames - 1; i < result.size(); i++) {
               if (i >= 0) {
                  IBulletChainRenderer.PositionRotation pr = result.get(i);
                  float blend = (float)(i - (result.size() - blendFrames - 1)) / (float)blendFrames;
                  double actualAngle = angle * (double)blend;
                  Vector3d newDir = rotateVector(new Vector3d(pr.direction()), rotationAxis, actualAngle);
                  Vector3d newNormal = rotateVector(new Vector3d(pr.normal()), rotationAxis, actualAngle);
                  result.set(i, new IBulletChainRenderer.PositionRotation(newDir, newNormal, new Vector3d(pr.position())));
               }
            }
         }
      }

      return result;
   }

   private static Vector3d rotateVector(Vector3d vector, Vector3d axis, double angle) {
      double cos = Math.cos(angle);
      double sin = Math.sin(angle);
      Vector3d result = new Vector3d(vector).mul(cos);
      Vector3d temp = new Vector3d(axis).cross(vector).mul(sin);
      result.add(temp);
      temp = new Vector3d(axis).mul(axis.dot(vector) * (1.0 - cos));
      result.add(temp);
      return result.normalize();
   }
}
