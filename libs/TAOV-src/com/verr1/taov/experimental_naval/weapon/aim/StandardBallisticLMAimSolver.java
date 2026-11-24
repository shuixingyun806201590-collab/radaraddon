package com.verr1.taov.experimental_naval.weapon.aim;

import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public final class StandardBallisticLMAimSolver {
   @NotNull
   public NavalAimSolution solve(@NotNull NavalAimQuery query, @NotNull Vector3d initialGuess, @NotNull NavalFineAimConfig config) {
      if (!query.isValid()) {
         return NavalAimSolution.empty(NavalAimSolveTier.FINE, "invalid_query");
      } else {
         Vector3dcAndDoubleResult result = Ballistics.standardAimPredictLM(
            query.extraVelocityWorld(),
            initialGuess,
            query.shooterPositionWorld(),
            query.targetPositionWorld(),
            query.targetVelocityWorld(),
            query.muzzleSpeed(),
            query.dragCoefficient(),
            query.gravity(),
            config.maxIterations(),
            config.tolerance(),
            config.lambda(),
            config.h()
         );
         if ("valid".equals(result.status()) && result.vector() != null && !(result.vector().lengthSquared() < 1.0E-8)) {
            Vector3d aimDirection = new Vector3d(result.vector()).normalize();
            Vector3d projectileVelocity = new Vector3d(aimDirection).mul(query.muzzleSpeed()).add(query.extraVelocityWorld());
            double time = Math.max(0.01, result.value());
            Vector3d projectileDelta = new Vector3d(Ballistics.standardBallisticArray(time, query.dragCoefficient(), query.gravity(), projectileVelocity));
            Vector3d projectilePosition = projectileDelta.add(query.shooterPositionWorld(), new Vector3d());
            Vector3d targetPosition = query.targetPositionWorld().fma(time, query.targetVelocityWorld(), new Vector3d());
            double spatialResidual = projectilePosition.distance(targetPosition);
            return new NavalAimSolution(
               NavalAimSolveTier.FINE, NavalAimSolveStatus.VALID, aimDirection, projectileVelocity, time, 0.0, spatialResidual, "lm_refined"
            );
         } else {
            return NavalAimSolution.empty(NavalAimSolveTier.FINE, result.status());
         }
      }
   }
}
