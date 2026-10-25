package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirAnchorAimSolver {
   private AirAnchorAimSolver() {
   }

   @NotNull
   public static AirAnchorAimSolution solveAimToPointNow(@NotNull AirSenseFrame sense, @NotNull AirWeaponView weapon, @NotNull Vector3dc anchorPoint) {
      AirBallisticPhysics physics = AirDogfightBallistics.ballisticPhysics(weapon);
      Vector3d fallbackDirection = AirDogfightBallistics.directDirection(weapon, anchorPoint, sense.front());
      if (physics == null) {
         return AirAnchorAimSolution.invalid(fallbackDirection, anchorPoint, estimateDirectTravelTime(weapon, anchorPoint), "missing_ballistic_physics");
      } else if (physics.launchEnvelope().muzzleVelocity() <= 1.0E-6) {
         return AirAnchorAimSolution.invalid(fallbackDirection, anchorPoint, 0.0, "zero_muzzle_velocity");
      } else {
         Vector3d tossPosition = AirDogfightBallistics.tossPosition(weapon);
         Vector3d extraVelocity = AirDogfightBallistics.extraVelocity(sense, weapon, physics);
         Vector3d initialGuess = new Vector3d(anchorPoint).sub(tossPosition);
         Vector3dcAndDoubleResult solved = Ballistics.standardAimPredictLM(
            extraVelocity,
            initialGuess,
            tossPosition,
            anchorPoint,
            new Vector3d(),
            physics.launchEnvelope().muzzleVelocity(),
            physics.drag(),
            physics.gravity(),
            20,
            0.1,
            0.1,
            1.0E-6
         );
         if (!"valid".equals(solved.status())) {
            return AirAnchorAimSolution.invalid(fallbackDirection, anchorPoint, estimateDirectTravelTime(weapon, anchorPoint), solved.status());
         } else {
            Vector3d aimDirection = VecMath.normalizeOrDefault(solved.vector(), fallbackDirection);
            Vector3d launchVelocity = new Vector3d(extraVelocity).fma(physics.launchEnvelope().muzzleVelocity(), aimDirection);
            Vector3d projectilePosition = new Vector3d(Ballistics.standardBallistic(solved.value(), physics.drag(), physics.gravity(), launchVelocity))
               .add(tossPosition);
            return new AirAnchorAimSolution(
               aimDirection, new Vector3d(anchorPoint), solved.value(), projectilePosition.distance(anchorPoint), true, "anchor_aim"
            );
         }
      }
   }

   private static double estimateDirectTravelTime(@NotNull AirWeaponView weapon, @NotNull Vector3dc anchorPoint) {
      AirBallisticPhysics physics = AirDogfightBallistics.ballisticPhysics(weapon);
      double muzzleVelocity = physics == null ? 0.0 : physics.launchEnvelope().muzzleVelocity();
      return muzzleVelocity <= 1.0E-6 ? 0.0 : AirDogfightBallistics.tossPosition(weapon).distance(anchorPoint) / muzzleVelocity;
   }
}
