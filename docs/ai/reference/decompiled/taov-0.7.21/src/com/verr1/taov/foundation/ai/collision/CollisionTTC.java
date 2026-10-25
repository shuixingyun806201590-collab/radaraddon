package com.verr1.taov.foundation.ai.collision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CollisionTTC {
   private static final double SAFETY_MARGIN = 0.5;

   public static double computeTTC(Vector3dc relPos, Vector3dc relVel, double R) {
      double a = relVel.lengthSquared();
      if (a == 0.0) {
         return relPos.length() < R ? 0.0 : Double.POSITIVE_INFINITY;
      } else {
         double b = relPos.dot(relVel);
         double c = relPos.lengthSquared() - R * R;
         double disc = b * b - a * c;
         if (disc < 0.0) {
            return Double.POSITIVE_INFINITY;
         } else {
            double sqrtDisc = Math.sqrt(disc);
            double t1 = (-b - sqrtDisc) / a;
            double t2 = (-b + sqrtDisc) / a;
            double ttc = Double.POSITIVE_INFINITY;
            if (t1 > 0.0) {
               ttc = Math.min(ttc, t1);
            }

            if (t2 > 0.0) {
               ttc = Math.min(ttc, t2);
            }

            return ttc;
         }
      }
   }

   public static double computeTTC(CollisionObject co, CollisionObject se, double margin) {
      return computeTTC(co.position().sub(se.position(), new Vector3d()), co.velocity().sub(se.velocity(), new Vector3d()), co.radius() + se.radius() + margin);
   }

   public static double computeTCPA(Vector3dc relPos, Vector3dc relVel) {
      double a = relVel.lengthSquared();
      if (a == 0.0) {
         return Double.POSITIVE_INFINITY;
      } else {
         double b = relPos.dot(relVel);
         double tcpa = -b / a;
         return tcpa > 0.0 ? tcpa : Double.POSITIVE_INFINITY;
      }
   }

   @NotNull
   public static <T> Optional<T> selectMostUrgentTarget(
      Vector3dc selfPosition,
      Vector3dc selfVelocity,
      double selfRadius,
      List<T> targets,
      Function<T, Vector3dc> getPosition,
      Function<T, Vector3dc> getVelocity,
      Function<T, Double> getRadius
   ) {
      double minTTC = Double.POSITIVE_INFINITY;
      T best = null;

      for (T target : targets) {
         Vector3dc relPos = getPosition.apply(target).sub(selfPosition, new Vector3d());
         Vector3dc relVel = getVelocity.apply(target).sub(selfVelocity, new Vector3d());
         double targetRadius = getRadius.apply(target);
         double R = selfRadius + targetRadius + 0.5;
         double ttc = computeTTC(relPos, relVel, R);
         if (ttc < minTTC) {
            minTTC = ttc;
            best = target;
         }
      }

      if (minTTC == Double.POSITIVE_INFINITY) {
         double minTCPA = Double.POSITIVE_INFINITY;

         for (T targetx : targets) {
            Vector3dc relPos = getPosition.apply(targetx).sub(selfPosition, new Vector3d());
            Vector3dc relVel = getVelocity.apply(targetx).sub(selfVelocity, new Vector3d());
            double tcpa = computeTCPA(relPos, relVel);
            if (tcpa < minTCPA) {
               minTCPA = tcpa;
               best = targetx;
            }
         }
      }

      return Optional.ofNullable(best);
   }

   @NotNull
   public static <T> List<T> selectKMostUrgentTarget(
      Vector3dc selfPosition,
      Vector3dc selfVelocity,
      double selfRadius,
      List<T> targets,
      Function<T, Vector3dc> getPosition,
      Function<T, Vector3dc> getVelocity,
      Function<T, Double> getRadius,
      int k
   ) {
      if (k > 0 && targets != null && !targets.isEmpty()) {
         Comparator<T> urgencyComparator = (t1, t2) -> {
            Vector3dc relPos1 = getPosition.apply(t1).sub(selfPosition, new Vector3d());
            Vector3dc relVel1 = getVelocity.apply(t1).sub(selfVelocity, new Vector3d());
            double r1 = selfRadius + getRadius.apply(t1) + 0.5;
            double ttc1 = computeTTC(relPos1, relVel1, r1);
            Vector3dc relPos2 = getPosition.apply(t2).sub(selfPosition, new Vector3d());
            Vector3dc relVel2 = getVelocity.apply(t2).sub(selfVelocity, new Vector3d());
            double r2 = selfRadius + getRadius.apply(t2) + 0.5;
            double ttc2 = computeTTC(relPos2, relVel2, r2);
            int cmp = Double.compare(ttc1, ttc2);
            if (cmp != 0) {
               return cmp;
            } else {
               double tcpa1 = computeTCPA(relPos1, relVel1);
               double tcpa2 = computeTCPA(relPos2, relVel2);
               return Double.compare(tcpa1, tcpa2);
            }
         };
         if (k >= targets.size()) {
            List<T> all = new ArrayList<>(targets);
            all.sort(urgencyComparator);
            return all;
         } else {
            PriorityQueue<T> pq = new PriorityQueue<>(k, (a, b) -> -urgencyComparator.compare((T)a, (T)b));

            for (T target : targets) {
               pq.offer(target);
               if (pq.size() > k) {
                  pq.poll();
               }
            }

            List<T> result = new ArrayList<>(pq);
            result.sort(urgencyComparator);
            return result;
         }
      } else {
         return new ArrayList<>();
      }
   }

   @NotNull
   public static List<CollisionObject> selectKMostUrgentTarget(CollisionObject self, List<CollisionObject> targets, int k) {
      return selectKMostUrgentTarget(
         self.position(), self.velocity(), self.radius(), targets, CollisionObject::position, CollisionObject::velocity, CollisionObject::radius, k
      );
   }

   @NotNull
   public static Optional<CollisionObject> selectMostUrgentTarget(CollisionObject self, List<CollisionObject> targets) {
      return selectMostUrgentTarget(
         self.position(), self.velocity(), self.radius(), targets, CollisionObject::position, CollisionObject::velocity, CollisionObject::radius
      );
   }

   public static double[] minDT(Vector3dc v_r, Vector3dc p_r) {
      double a = v_r.dot(v_r);
      if (a == 0.0) {
         return new double[]{p_r.length(), 0.0};
      } else {
         double b = 2.0 * p_r.dot(v_r);
         double c = p_r.dot(p_r);
         double t_min = -b / (2.0 * a);
         double d_min = Math.sqrt(c - b * b / (4.0 * a));
         return t_min < 0.0 ? new double[]{p_r.length(), 0.0} : new double[]{d_min, t_min};
      }
   }
}
