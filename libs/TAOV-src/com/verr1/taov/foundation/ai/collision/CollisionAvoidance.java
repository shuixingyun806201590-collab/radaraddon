package com.verr1.taov.foundation.ai.collision;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.numeric.Optimizers;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleBiFunction;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction22;
import com.verr1.taov.foundation.ai.numeric.results.Result;
import com.verr1.taov.foundation.ai.numeric.results.TwoNumericResult;
import java.util.List;
import java.util.function.BiFunction;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CollisionAvoidance {
   private static final Vector3dc Y = new Vector3d(0.0, 1.0, 0.0);
   private static final Vector3dc X = new Vector3d(1.0, 0.0, 0.0);
   private static final Vector3dc Z = new Vector3d(0.0, 0.0, 1.0);
   private static final Vector3dc nY = new Vector3d(0.0, -1.0, 0.0);
   private static final Vector3dc nX = new Vector3d(-1.0, 0.0, 0.0);
   private static final Vector3dc nZ = new Vector3d(0.0, 0.0, -1.0);
   private static final double RANGE = Math.PI / 2;

   public static boolean mayCollide(Vector3dc ps, Vector3dc vs, Vector3dc vi, double r, List<CollisionObject> obstacles) {
      boolean collisionPossible = false;

      for (CollisionObject ob : obstacles) {
         CollisionObject relOb = CollisionObject.relative(ps, vs, r, ob);
         double ttc = CollisionTTC.computeTTC(relOb.position(), relOb.velocity(), relOb.radius());
         if (Double.isFinite(ttc)) {
            collisionPossible = true;
            break;
         }
      }

      return collisionPossible;
   }

   public static BiFunction<Double, Double, Vector3dc> createToVector(Vector3dc vs, Vector3dc vi) {
      double v0 = vs.length();
      Vector3dc dir = MathUtils.safeNormalize(vs, vi);
      Vector3dc h = horizontal(dir);
      Vector3dc v = vertical(dir);
      return (rh, rv) -> new Vector3d(dir).rotateAxis(rh, h.x(), h.y(), h.z()).rotateAxis(rv, v.x(), v.y(), v.z()).normalize(v0);
   }

   public static DoubleBiFunction createLoss(Vector3dc ps, Vector3dc vs, Vector3dc vi, double r, List<CollisionObject> obstacles) {
      double EPS = 0.1;
      double K_COLLISION = 10000.0;
      double K_DISTANCE = 0.0;
      double K_DIRECTION = 50.0;
      double TAU = 1.0;
      double K = 50.0;
      List<CollisionObject> obs0 = obstacles.stream().map(ob -> CollisionObject.relative(ps, new Vector3d(), r, ob)).toList();
      double v0 = vs.length();
      Vector3dc dir = MathUtils.safeNormalize(vs, vi);
      Vector3dc h = horizontal(dir);
      Vector3dc v = vertical(dir);
      return (rh, rv) -> {
         Vector3dc testV = new Vector3d(dir).rotateAxis(rh, h.x(), h.y(), h.z()).rotateAxis(rv, v.x(), v.y(), v.z()).normalize(v0);
         double totalLoss = 0.0;

         for (CollisionObject ob : obs0) {
            Vector3dc relVel = ob.velocity().sub(testV, new Vector3d());
            Vector3dc relPos = ob.position();
            double ttc = CollisionTTC.computeTTC(relPos, relVel, ob.radius());
            double[] dt = CollisionTTC.minDT(relVel, relPos);
            double d_min = Double.isFinite(ttc) ? ob.radius() : dt[0];
            double t_min = Double.isFinite(ttc) ? ttc : dt[1];
            double time_penalty = timePenalty(ttc, t_min, 0.1, 50.0);
            double dist_penalty = Math.exp(-(d_min * d_min) / (r * r));
            double past_decay = t_min < 0.0 ? Math.exp(-(t_min * t_min / 1.0 * 1.0)) : 1.0;
            double collisionPenalty = 10000.0 * time_penalty * dist_penalty * past_decay;
            double t_weight = t_min > 0.0 ? 1.0 : smoothNegative(t_min);
            double distanceTerm = -0.0 * t_weight * d_min;
            totalLoss += collisionPenalty + distanceTerm;
         }

         double angleToVi = testV.angle(vi);
         double directionPenalty = 50.0 * (1.0 - Math.cos(angleToVi));
         return totalLoss + directionPenalty;
      };
   }

   private static double timePenalty(double ttc, double t_min, double EPS, double k) {
      double effective_ttc;
      if (Double.isFinite(ttc)) {
         effective_ttc = ttc;
      } else {
         effective_ttc = t_min / (1.0 + Math.exp(-k * t_min));
      }

      return 1.0 / (effective_ttc + EPS);
   }

   public static Result<Vector3dc> avoid(Vector3dc ps, Vector3dc vs, Vector3dc vi, double r, List<CollisionObject> obstacles) {
      if (obstacles.isEmpty()) {
         return new CollisionAvoidance.AvoidanceResult(vi, "valid");
      } else {
         double EPS = 1.0E-6;
         double K_COLLISION = 100.0;
         double K_DISTANCE = 100.0;
         double K_DIRECTION = 0.0;
         List<CollisionObject> obs0 = obstacles.stream().map(ob -> CollisionObject.relative(ps, new Vector3d(), r, ob)).toList();
         double v0 = vs.length();
         Vector3dc dir = MathUtils.safeNormalize(vs, vi);
         Vector3dc h = horizontal(dir);
         Vector3dc v = vertical(dir);
         DoubleBiFunction loss = (rh, rv) -> {
            Vector3dc testV = new Vector3d(dir).rotateAxis(rh, h.x(), h.y(), h.z()).rotateAxis(rv, v.x(), v.y(), v.z()).normalize(v0);
            double totalLoss = 0.0;

            for (CollisionObject ob : obs0) {
               Vector3dc relVel = ob.velocity().sub(testV, new Vector3d());
               Vector3dc relPos = ob.position();
               double ttc = CollisionTTC.computeTTC(relPos, relVel, ob.radius());
               double[] dt = CollisionTTC.minDT(relVel, relPos);
               double d_min = dt[0];
               double t_min = dt[1];
               if (!Double.isFinite(ttc)) {
                  ttc = t_min;
               }

               double collisionPenalty = 100.0 / (ttc + 1.0E-6);
               double t_weight = t_min > 0.0 ? 1.0 : smoothNegative(t_min);
               double distanceTerm = -100.0 * t_weight * d_min;
               totalLoss += collisionPenalty + distanceTerm;
            }

            double angleToVi = testV.angle(vi);
            double directionPenalty = 0.0 * (1.0 - Math.cos(angleToVi));
            return totalLoss + directionPenalty;
         };
         DoubleFunction22 projector = (rh, rv) -> new double[]{MathUtils.clamp(rh, -Math.PI / 2, Math.PI / 2), MathUtils.clamp(rv, -Math.PI / 2, Math.PI / 2)};
         TwoNumericResult result = Optimizers.grad(loss, projector, 0.0, 120, 0.0, 0.0, 1.0E-4, 1.0E-4, 1.0E-4, 0.95, 1.0E-6);
         double vh = result.x();
         double vv = result.y();
         Vector3dc bestDir = new Vector3d(dir).rotateAxis(vh, h.x(), h.y(), h.z()).rotateAxis(vv, v.x(), v.y(), v.z()).normalize();
         return new CollisionAvoidance.AvoidanceResult(bestDir, result.status());
      }
   }

   private static double smoothNegative(double x) {
      return x >= 0.0 ? 1.0 : Math.exp(-x * x);
   }

   public static Vector3d vertical(Vector3dc dir) {
      double dotY = dir.dot(Y);
      return Math.abs(dotY) > 0.9 ? dir.cross(nX, new Vector3d()).normalize() : new Vector3d(dir).cross(Y).cross(dir).normalize();
   }

   public static Vector3d horizontal(Vector3dc dir) {
      double dotY = dir.dot(Y);
      return Math.abs(dotY) > 0.9 ? new Vector3d(Z) : new Vector3d(dir).cross(Y).normalize();
   }

   public static record AvoidanceResult(Vector3dc bestDirection, String status) implements Result<Vector3dc> {
      public static final CollisionAvoidance.AvoidanceResult INVALID = new CollisionAvoidance.AvoidanceResult(
         new Vector3d(0.0, 0.0, 1.0), "solved but invalid solution"
      );

      public Vector3dc value() {
         return this.bestDirection;
      }
   }
}
