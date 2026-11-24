package com.verr1.taov.unstable.valkyrienskies.controls;

import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AIControlUtils {
   public static Vector3dc randUnit3d() {
      double theta = Math.random() * 2.0 * Math.PI;
      double phi = Math.acos(2.0 * Math.random() - 1.0);
      double x = Math.sin(phi) * Math.cos(theta);
      double y = Math.sin(phi) * Math.sin(theta);
      double z = Math.cos(phi);
      return new Vector3d(x, y, z);
   }

   public static double circumcircleRadius(Vector3dc A, Vector3dc B, Vector3dc C) {
      double a = B.distance(C);
      double b = A.distance(C);
      double c = A.distance(B);
      Vector3d AB = new Vector3d(B).sub(A);
      Vector3d AC = new Vector3d(C).sub(A);
      Vector3d cross = new Vector3d();
      AB.cross(AC, cross);
      double area = 0.5 * cross.length();
      return area < 1.0E-10 ? Double.POSITIVE_INFINITY : a * b * c / (4.0 * area);
   }

   public static int closestIndex(List<Vector3dc> curve, Vector3dc position) {
      int result = 0;
      double minDistance = Double.POSITIVE_INFINITY;

      for (int i = 0; i < curve.size(); i++) {
         Vector3dc point = curve.get(i);
         double distance = point.distance(position);
         if (distance < minDistance) {
            minDistance = distance;
            result = i;
         }
      }

      return result;
   }

   public static Vector3dc projection(Vector3dc v, Vector3dc ref) {
      return (Vector3dc)(ref.lengthSquared() < 1.0E-8 ? v : new Vector3d(ref).mul(v.dot(ref) / ref.lengthSquared()));
   }

   public static boolean sameSide(Vector3dc v0, Vector3dc v1, Vector3dc ref) {
      Vector3dc tang0 = v0.sub(projection(v0, ref), new Vector3d());
      Vector3dc tang1 = v1.sub(projection(v1, ref), new Vector3d());
      return tang1.dot(tang0) > 0.0;
   }

   public static Vector3dc projection(Vector3dc v, Vector3dc refX, Vector3dc refY) {
      Vector3d n = new Vector3d(refX).cross(refY);
      double nDotN = n.dot(n);
      if (Math.abs(nDotN) < 1.0E-10) {
         throw new IllegalArgumentException("Vectors refX and refY are parallel; cannot define refX plane.");
      } else {
         double cDotN = v.dot(n);
         double k = cDotN / nDotN;
         Vector3d projN = new Vector3d(n).mul(k);
         return new Vector3d(v).sub(projN);
      }
   }

   public static Vector3dc aimPredict(Vector3dc p_t, Vector3dc v_t, Vector3dc p_c, double v_b) {
      Vector3d p_rel = new Vector3d(p_t).sub(p_c);
      double v_t_mag_sq = v_t.lengthSquared();
      double a = v_t_mag_sq - v_b * v_b;
      double b = 2.0 * v_t.dot(p_rel);
      double c = p_rel.lengthSquared();
      double delta = b * b - 4.0 * a * c;
      if (delta < 0.0) {
         return null;
      } else {
         double sqrtDelta = Math.sqrt(delta);
         double t1 = (-b + sqrtDelta) / (2.0 * a);
         double t2 = (-b - sqrtDelta) / (2.0 * a);
         double t_hit = Double.POSITIVE_INFINITY;
         if (t1 > 0.0) {
            t_hit = t1;
         }

         if (t2 > 0.0 && t2 < t_hit) {
            t_hit = t2;
         }

         return t_hit == Double.POSITIVE_INFINITY ? null : new Vector3d(v_t).mul(t_hit).add(p_t);
      }
   }

   public static Vector3d tangent(Vector3dc v, Vector3dc ref) {
      return v.sub(pedal(ref, new Vector3d(), v), new Vector3d());
   }

   public static Vector3d pedal(Vector3dc A, Vector3dc B, Vector3dc P) {
      Vector3d AB = new Vector3d(B).sub(A);
      Vector3d AP = new Vector3d(P).sub(A);
      double abLengthSquared = AB.lengthSquared();
      if (abLengthSquared < 1.0E-10) {
         return new Vector3d(A);
      } else {
         double t = AP.dot(AB) / abLengthSquared;
         t = Math.max(0.0, Math.min(1.0, t));
         return new Vector3d(A).fma(t, AB);
      }
   }

   public static double pedalFromA(Vector3dc A, Vector3dc B, Vector3dc P) {
      Vector3d AB = new Vector3d(B).sub(A);
      Vector3d AP = new Vector3d(P).sub(A);
      double abLengthSquared = AB.lengthSquared();
      return abLengthSquared < 1.0E-10 ? Double.POSITIVE_INFINITY : AP.dot(AB) / abLengthSquared;
   }

   public static Vector3d circumcenter(Vector3dc a, Vector3dc b, Vector3dc c) {
      Vector3d abMid = new Vector3d(a).add(b).mul(0.5);
      Vector3d bcMid = new Vector3d(b).add(c).mul(0.5);
      Vector3d abDir = new Vector3d(b).sub(a);
      Vector3d bcDir = new Vector3d(c).sub(b);
      Vector3d abPerp = new Vector3d(-abDir.y(), abDir.x(), 0.0);
      Vector3d bcPerp = new Vector3d(-bcDir.y(), bcDir.x(), 0.0);
      double denominator = abPerp.x() * bcPerp.y() - abPerp.y() * bcPerp.x();
      if (Math.abs(denominator) < 1.0E-10) {
         return new Vector3d(abMid);
      } else {
         double t = ((bcMid.x() - abMid.x()) * bcPerp.y() - (bcMid.y() - abMid.y()) * bcPerp.x()) / denominator;
         return new Vector3d(abMid).fma(t, abPerp);
      }
   }
}
