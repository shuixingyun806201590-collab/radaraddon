package com.verr1.taov.experimental_ai.navigation.weapon;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.air.AttackAirAction;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirPursuitWeaponSolver {
   private AirPursuitWeaponSolver() {
   }

   @NotNull
   public static AirPursuitWeaponSolution solveRocket(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirBallisticWeaponLeadProfile profile
   ) {
      AirWeaponLeadSolution lead = AirBallisticWeaponSolver.solveRocket(context, target, weapon, profile);
      AirPursuitWeaponSolver.SolveFrame frame = AirPursuitWeaponSolver.SolveFrame.capture(context, target);
      Vector3d meetXz = new Vector3d(frame.relXz()).fma(lead.timeToReference(), frame.targetVelocityXz());
      Vector3d referenceXz = new Vector3d(lead.projectileImpact()).sub(frame.selfPosition()).setComponent(1, 0.0);
      Vector3d interceptError = referenceXz.sub(meetXz, new Vector3d());
      Vector3d axis = axisReference(frame.targetVelocityXz(), frame.horizontalFront());
      Vector3d lateral = lateralAxis(axis);
      Vector3d closingAxis = VecMath.normalizeOrDefault(meetXz, axis);
      return new AirPursuitWeaponSolution(lead, interceptError.dot(axis), interceptError.dot(lateral), -interceptError.dot(closingAxis), lead.reason());
   }

   @NotNull
   public static AirPursuitWeaponSolution solveDirectFire(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirDirectFireWeaponLeadProfile profile
   ) {
      AirBallisticPhysics physics = ballisticPhysics(weapon);
      AirPursuitWeaponSolver.SolveFrame frame = AirPursuitWeaponSolver.SolveFrame.capture(context, target);
      if (physics == null) {
         return fallback(frame, profile, "missing_ballistic_physics");
      } else {
         Quaterniondc quaternion = context.sense().quaternionToWorld();
         if (quaternion == null) {
            return fallback(frame, profile, "missing_quaternion");
         } else {
            Vector3d targetExtrapolated = new Vector3d(frame.targetPosition()).fma(profile.aimExtrapolateTime(), frame.targetVelocity());
            Vector3d initialGuess = targetExtrapolated.sub(frame.selfPosition(), new Vector3d());
            Vector3d guidance = VecMath.normalizeOrDefault(
               AttackAirAction.standardAimPredictLM(
                  physics.launchEnvelope().muzzleVelocity(),
                  targetExtrapolated,
                  frame.selfPosition(),
                  frame.targetVelocity(),
                  frame.selfVelocity(),
                  frame.selfAngularVelocity(),
                  initialGuess,
                  quaternion,
                  weapon.mount().offsetInShip(),
                  physics.drag(),
                  physics.gravity()
               ),
               frame.front()
            );
            Vector3dcAndDoubleResult currentLoss = AttackAirAction.standardAimLossLM(
               physics.launchEnvelope().muzzleVelocity(),
               frame.targetPosition(),
               frame.selfPosition(),
               frame.targetVelocity(),
               frame.selfVelocity(),
               frame.selfAngularVelocity(),
               frame.front(),
               quaternion,
               weapon.mount().offsetInShip(),
               physics.drag(),
               physics.gravity()
            );
            boolean valid = "valid".equals(currentLoss.status());
            double hitTime = valid ? currentLoss.value() : Math.max(profile.fallbackLeadTime(), profile.aimExtrapolateTime());
            Vector3d targetFuture = new Vector3d(frame.targetPosition()).fma(hitTime, frame.targetVelocity());
            Vector3d lossXz = valid && currentLoss.vector() != null ? new Vector3d(currentLoss.vector()).setComponent(1, 0.0) : new Vector3d();
            Vector3d axis = axisReference(frame.targetVelocityXz(), frame.horizontalFront());
            Vector3d lateral = lateralAxis(axis);
            Vector3d closingAxis = VecMath.normalizeOrDefault(targetFuture.sub(frame.selfPosition(), new Vector3d()).setComponent(1, 0.0), axis);
            double signedAxis = lossXz.dot(axis);
            double signedLateral = lossXz.dot(lateral);
            double axisError = Math.abs(signedAxis);
            double lateralError = Math.abs(signedLateral);
            AirWeaponLeadSolution lead = new AirWeaponLeadSolution(
               guidance,
               targetFuture,
               targetFuture,
               hitTime,
               axisError,
               lateralError,
               valid
                  && axisError <= profile.releaseAxisTolerance()
                  && lateralError <= profile.releaseLateralTolerance()
                  && weapon.readiness().cooldownTicks() <= 0
                  && weapon.readiness().remain() > 0,
               valid,
               valid ? "direct_fire" : currentLoss.status()
            );
            return new AirPursuitWeaponSolution(lead, signedAxis, signedLateral, -lossXz.dot(closingAxis), lead.reason());
         }
      }
   }

   @NotNull
   private static AirPursuitWeaponSolution fallback(
      @NotNull AirPursuitWeaponSolver.SolveFrame frame, @NotNull AirDirectFireWeaponLeadProfile profile, @NotNull String reason
   ) {
      double hitTime = Math.max(profile.fallbackLeadTime(), profile.aimExtrapolateTime());
      Vector3d predictedTarget = new Vector3d(frame.targetPosition()).fma(hitTime, frame.targetVelocity());
      AirWeaponLeadSolution lead = new AirWeaponLeadSolution(
         predictedTarget.sub(frame.selfPosition(), new Vector3d()),
         predictedTarget,
         predictedTarget,
         hitTime,
         Double.POSITIVE_INFINITY,
         Double.POSITIVE_INFINITY,
         false,
         false,
         reason
      );
      return new AirPursuitWeaponSolution(lead, 0.0, 0.0, 0.0, reason);
   }

   @Nullable
   private static AirBallisticPhysics ballisticPhysics(@NotNull AirWeaponView weapon) {
      return weapon.physics() instanceof AirBallisticPhysics physics ? physics : null;
   }

   @NotNull
   private static Vector3d axisReference(@NotNull Vector3dc targetVelocityXz, @NotNull Vector3dc fallback) {
      return VecMath.normalizeOrDefault(targetVelocityXz, fallback);
   }

   @NotNull
   private static Vector3d lateralAxis(@NotNull Vector3dc axis) {
      return VecMath.normalizeOrDefault(new Vector3d(-axis.z(), 0.0, axis.x()), new Vector3d(-1.0, 0.0, 0.0));
   }

   private static record SolveFrame(
      Vector3d selfPosition,
      Vector3d selfVelocity,
      Vector3d selfAngularVelocity,
      Vector3d front,
      Vector3d horizontalFront,
      Vector3d targetPosition,
      Vector3d targetVelocity,
      Vector3d targetVelocityXz,
      Vector3d relXz,
      double along
   ) {
      @NotNull
      private static AirPursuitWeaponSolver.SolveFrame capture(@NotNull AirIntentContext context, @NotNull INonNullAITarget target) {
         Vector3d selfPosition = new Vector3d(context.sense().position());
         Vector3d selfVelocity = new Vector3d(context.sense().velocity());
         Vector3d selfAngularVelocity = new Vector3d(context.sense().angularVelocity());
         Vector3d front = VecMath.normalizeOrDefault(context.sense().front(), selfVelocity);
         Vector3d horizontalFront = VecMath.horizontalizeOrDefault(front, selfVelocity);
         Vector3d targetPosition = new Vector3d(target.position());
         Vector3d targetVelocity = new Vector3d(target.velocity());
         Vector3d targetVelocityXz = new Vector3d(targetVelocity).setComponent(1, 0.0);
         Vector3d relXz = targetPosition.sub(selfPosition, new Vector3d()).setComponent(1, 0.0);
         double along = targetPosition.sub(selfPosition, new Vector3d()).dot(front);
         return new AirPursuitWeaponSolver.SolveFrame(
            selfPosition, selfVelocity, selfAngularVelocity, front, horizontalFront, targetPosition, targetVelocity, targetVelocityXz, relXz, along
         );
      }
   }
}
