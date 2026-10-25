package com.verr1.taov.experimental_naval.weapon.aim;

import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.Optimizers;
import com.verr1.taov.foundation.ai.numeric.StandardBallisticUtils;
import com.verr1.taov.foundation.ai.numeric.results.FsolveResult;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public final class StandardBallisticCoarseAimSolver {
   @NotNull
   public NavalAimSolution solve(@NotNull NavalAimQuery query, @NotNull NavalCoarseAimConfig config) {
      if (!query.isValid()) {
         return NavalAimSolution.empty(NavalAimSolveTier.COARSE, "invalid_query");
      } else {
         double nominalTime = query.relativeTargetPosition().length() / Math.max(query.muzzleSpeed(), 1.0E-6);
         double minTime = Math.max(config.minTime(), nominalTime * config.minTimeScale());
         double maxTime = Math.min(config.maxTime(), nominalTime * config.maxTimeScale() + config.extraTime());
         if (maxTime <= minTime + 1.0E-6) {
            maxTime = minTime + Math.max(0.25, config.extraTime());
         }

         Function<Double, Double> speedLoss = t -> this.speedLoss(query, t);
         StandardBallisticCoarseAimSolver.Bracket bracket = null;
         double bestTime = minTime;
         double bestLoss = Double.POSITIVE_INFINITY;
         double previousTime = minTime;
         double previousLoss = Double.NaN;
         boolean hasPrevious = false;

         for (int i = 0; i < config.sampleCount(); i++) {
            double alpha = config.sampleCount() <= 1 ? 0.0 : (double)i / (double)(config.sampleCount() - 1);
            double time = minTime + alpha * (maxTime - minTime);
            double loss = speedLoss.apply(time);
            if (Double.isFinite(loss)) {
               double absLoss = Math.abs(loss);
               if (absLoss < bestLoss) {
                  bestLoss = absLoss;
                  bestTime = time;
               }

               if (hasPrevious && previousLoss * loss <= 0.0) {
                  bracket = new StandardBallisticCoarseAimSolver.Bracket(previousTime, time);
                  break;
               }

               hasPrevious = true;
               previousTime = time;
               previousLoss = loss;
            }
         }

         double solvedTime = Double.NaN;
         NavalAimSolveStatus status = NavalAimSolveStatus.NO_SOLUTION;
         String reason = "coarse_no_solution";
         if (bracket != null) {
            FsolveResult root = Optimizers.bsolve(speedLoss, config.rootTolerance(), bracket.left(), bracket.right(), config.refineIterations());
            if (Double.isFinite(root.value()) && root.loss() <= config.rootTolerance()) {
               solvedTime = root.value();
               status = NavalAimSolveStatus.VALID;
               reason = "coarse_bracket_root";
            }
         }

         if (!Double.isFinite(solvedTime)) {
            FsolveResult refined = Optimizers.fsolve(speedLoss, config.rootTolerance(), bestTime, config.refineGradient(), config.refineIterations());
            if (Double.isFinite(refined.value()) && refined.loss() <= config.rootTolerance()) {
               solvedTime = refined.value();
               status = NavalAimSolveStatus.VALID;
               reason = "coarse_refined_root";
            }
         }

         if (!Double.isFinite(solvedTime)) {
            solvedTime = bestTime;
            StandardBallisticCoarseAimSolver.VelocityComponents approximate = this.computeVelocityComponents(query, bestTime);
            if (approximate.valid() && approximate.speedResidual() <= config.approximateSpeedTolerance()) {
               status = NavalAimSolveStatus.APPROXIMATE;
               reason = "coarse_approximate";
            }
         }

         return !status.isUsable() ? NavalAimSolution.empty(NavalAimSolveTier.COARSE, reason) : this.buildSolution(query, solvedTime, status, reason);
      }
   }

   @NotNull
   private NavalAimSolution buildSolution(@NotNull NavalAimQuery query, double solvedTime, @NotNull NavalAimSolveStatus status, @NotNull String reason) {
      StandardBallisticCoarseAimSolver.VelocityComponents components = this.computeVelocityComponents(query, solvedTime);
      if (!components.valid()) {
         return NavalAimSolution.empty(NavalAimSolveTier.COARSE, "coarse_invalid_components");
      } else {
         Vector3d relativeVelocity = components.relativeMuzzleVelocity();
         if (relativeVelocity.lengthSquared() < 1.0E-8) {
            return NavalAimSolution.empty(NavalAimSolveTier.COARSE, "coarse_zero_direction");
         } else {
            Vector3d aimDirection = new Vector3d(relativeVelocity).normalize();
            Vector3d projectileVelocity = new Vector3d(aimDirection).mul(query.muzzleSpeed()).add(query.extraVelocityWorld());
            Vector3d projectileDelta = new Vector3d(Ballistics.standardBallisticArray(solvedTime, query.dragCoefficient(), query.gravity(), projectileVelocity));
            Vector3d projectilePosition = projectileDelta.add(query.shooterPositionWorld(), new Vector3d());
            Vector3d targetPosition = query.targetPositionWorld().fma(solvedTime, query.targetVelocityWorld(), new Vector3d());
            double spatialResidual = projectilePosition.distance(targetPosition);
            return new NavalAimSolution(
               NavalAimSolveTier.COARSE, status, aimDirection, projectileVelocity, solvedTime, components.speedResidual(), spatialResidual, reason
            );
         }
      }
   }

   private double speedLoss(@NotNull NavalAimQuery query, double time) {
      StandardBallisticCoarseAimSolver.VelocityComponents components = this.computeVelocityComponents(query, time);
      if (!components.valid()) {
         return Double.NaN;
      } else {
         double speed = components.relativeMuzzleVelocity().length();
         return speed * speed - query.muzzleSpeed() * query.muzzleSpeed();
      }
   }

   @NotNull
   private StandardBallisticCoarseAimSolver.VelocityComponents computeVelocityComponents(@NotNull NavalAimQuery query, double time) {
      if (!(time > 0.0)) {
         return StandardBallisticCoarseAimSolver.VelocityComponents.invalid();
      } else {
         double horizontalScale = this.safeFlatScale(time, query.dragCoefficient());
         if (horizontalScale > 1.0E-8 && Double.isFinite(horizontalScale)) {
            Vector3d futureTarget = query.targetPositionWorld().fma(time, query.targetVelocityWorld(), new Vector3d());
            Vector3d relative = futureTarget.sub(query.shooterPositionWorld(), new Vector3d());
            double gravityOffset = this.safeVerticalOffset(time, query.dragCoefficient(), query.gravity());
            Vector3d requiredWorldVelocity = new Vector3d(
               relative.x() / horizontalScale, (relative.y() - gravityOffset) / horizontalScale, relative.z() / horizontalScale
            );
            Vector3d relativeMuzzleVelocity = requiredWorldVelocity.sub(query.extraVelocityWorld(), new Vector3d());
            double speedResidual = Math.abs(relativeMuzzleVelocity.length() - query.muzzleSpeed());
            return new StandardBallisticCoarseAimSolver.VelocityComponents(requiredWorldVelocity, relativeMuzzleVelocity, speedResidual, true);
         } else {
            return StandardBallisticCoarseAimSolver.VelocityComponents.invalid();
         }
      }
   }

   private double safeFlatScale(double time, double dragCoefficient) {
      return dragCoefficient <= 1.0E-8 ? time : StandardBallisticUtils.flatDistance(1.0, time, dragCoefficient);
   }

   private double safeVerticalOffset(double time, double dragCoefficient, double gravity) {
      return dragCoefficient <= 1.0E-8 ? 0.5 * gravity * time * time : StandardBallisticUtils.dropDistance(time, 0.0, dragCoefficient, gravity);
   }

   private static record Bracket(double left, double right) {
   }

   private static record VelocityComponents(Vector3d requiredWorldVelocity, Vector3d relativeMuzzleVelocity, double speedResidual, boolean valid) {
      private static StandardBallisticCoarseAimSolver.VelocityComponents invalid() {
         return new StandardBallisticCoarseAimSolver.VelocityComponents(new Vector3d(), new Vector3d(), Double.POSITIVE_INFINITY, false);
      }
   }
}
