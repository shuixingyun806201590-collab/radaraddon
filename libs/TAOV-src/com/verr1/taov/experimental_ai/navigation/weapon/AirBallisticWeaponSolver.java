package com.verr1.taov.experimental_ai.navigation.weapon;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.util.BombMath;
import com.verr1.taov.experimental_ai.util.ImpactResult;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.util.WeaponMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirRocketPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirBallisticWeaponSolver {
   private AirBallisticWeaponSolver() {
   }

   @NotNull
   public static AirWeaponLeadSolution solveBomb(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirBallisticWeaponLeadProfile profile
   ) {
      AirBallisticWeaponSolver.SolveFrame frame = AirBallisticWeaponSolver.SolveFrame.capture(context, target);
      if (frame.targetDistance() > profile.preciseSolveMaxDistance()) {
         return farReference(frame, profile);
      } else {
         AirBallisticPhysics physics = ballisticPhysics(weapon);
         if (physics == null) {
            return fallback(frame, profile, "missing_ballistic_physics");
         } else {
            ImpactResult impact = BombMath.bombImpact(
               weapon.mount().tossVelocity(physics), weapon.mount().tossPosition(), frame.targetPosition().y(), physics.drag(), physics.gravity()
            );
            return !"valid".equals(impact.status())
               ? fallback(frame, profile, impact.status())
               : fromImpact(frame, impact.impact(), impact.t(), weapon, profile, "ballistic_bomb");
         }
      }
   }

   @NotNull
   public static AirWeaponLeadSolution solveRocket(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirBallisticWeaponLeadProfile profile
   ) {
      AirBallisticWeaponSolver.SolveFrame frame = AirBallisticWeaponSolver.SolveFrame.capture(context, target);
      if (frame.targetDistance() > profile.preciseSolveMaxDistance()) {
         return farReference(frame, profile);
      } else {
         AirRocketPhysics physics = rocketPhysics(weapon);
         if (physics == null) {
            return fallback(frame, profile, "missing_rocket_physics");
         } else {
            ImpactResult impact = WeaponMath.rocketImpact(
               weapon.mount().tossVelocity(physics),
               weapon.mount().tossPosition(),
               frame.targetPosition().y(),
               physics.drag(),
               physics.gravity(),
               0.12,
               Math.max(0, (int)Math.round(physics.thrustTime())),
               physics.steadyStateVelocity()
            );
            return !"valid".equals(impact.status())
               ? fallback(frame, profile, impact.status())
               : fromImpact(frame, impact.impact(), impact.t(), weapon, profile, "ballistic_rocket");
         }
      }
   }

   @NotNull
   private static AirWeaponLeadSolution fromImpact(
      @NotNull AirBallisticWeaponSolver.SolveFrame frame,
      @NotNull Vector3dc projectileImpact,
      double hitTime,
      @NotNull AirWeaponView weapon,
      @NotNull AirBallisticWeaponLeadProfile profile,
      @NotNull String reason
   ) {
      Vector3d meetXz = new Vector3d(frame.relXz()).fma(hitTime, frame.targetVelocityXz());
      Vector3d leadReferencePoint = new Vector3d(frame.targetPosition()).fma(hitTime, frame.targetVelocityXz()).setComponent(1, frame.targetPosition().y());
      Vector3d selfToImpact = VecMath.normalizeOrDefault(new Vector3d(meetXz.x(), 0.0, meetXz.z()), frame.horizontalFront());
      Vector3d impactRelativeXz = new Vector3d(projectileImpact).sub(frame.selfPosition()).setComponent(1, 0.0);
      Vector3d interceptError = impactRelativeXz.sub(meetXz, new Vector3d());
      Vector3d axisReference = frame.targetVelocityXz().lengthSquared() < 1.0E-6
         ? new Vector3d(frame.horizontalFront())
         : frame.targetVelocityXz().normalize(new Vector3d());
      Vector3d axisComponent = VecMath.projection(interceptError, axisReference);
      Vector3d lateralComponent = interceptError.sub(axisComponent, new Vector3d());
      double axisError = axisComponent.length();
      double lateralError = lateralComponent.length();
      boolean releaseWindow = frame.along() > 0.0
         && axisError <= profile.releaseAxisTolerance()
         && lateralError <= profile.releaseLateralTolerance()
         && weapon.readiness().cooldownTicks() <= 0
         && weapon.readiness().remain() > 0;
      return new AirWeaponLeadSolution(
         selfToImpact, new Vector3d(projectileImpact), leadReferencePoint, hitTime, axisError, lateralError, releaseWindow, true, reason
      );
   }

   @NotNull
   private static AirWeaponLeadSolution farReference(@NotNull AirBallisticWeaponSolver.SolveFrame frame, @NotNull AirBallisticWeaponLeadProfile profile) {
      double hitTime = Math.max(0.25, profile.fallbackLeadTime());
      Vector3d meetXz = new Vector3d(frame.relXz()).fma(hitTime, frame.targetVelocityXz());
      Vector3d guidance = VecMath.normalizeOrDefault(new Vector3d(meetXz.x(), 0.0, meetXz.z()), frame.horizontalFront());
      Vector3d coarseReference = new Vector3d(frame.selfPosition())
         .fma(profile.farReferenceAheadDistance(), frame.horizontalFront())
         .setComponent(1, frame.targetPosition().y());
      return new AirWeaponLeadSolution(
         guidance, coarseReference, coarseReference, hitTime, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, false, false, "far_reference"
      );
   }

   @NotNull
   private static AirWeaponLeadSolution fallback(
      @NotNull AirBallisticWeaponSolver.SolveFrame frame, @NotNull AirBallisticWeaponLeadProfile profile, @NotNull String reason
   ) {
      double hitTime = Math.max(0.25, profile.fallbackLeadTime());
      Vector3d meetXz = new Vector3d(frame.relXz()).fma(hitTime, frame.targetVelocityXz());
      Vector3d guidance = VecMath.normalizeOrDefault(new Vector3d(meetXz.x(), 0.0, meetXz.z()), frame.horizontalFront());
      Vector3d predictedTarget = new Vector3d(frame.targetPosition()).fma(hitTime, frame.targetVelocityXz());
      return new AirWeaponLeadSolution(
         guidance, predictedTarget, predictedTarget, hitTime, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, false, false, reason
      );
   }

   @Nullable
   private static AirBallisticPhysics ballisticPhysics(@NotNull AirWeaponView weapon) {
      return weapon.physics() instanceof AirBallisticPhysics physics ? physics : null;
   }

   @Nullable
   private static AirRocketPhysics rocketPhysics(@NotNull AirWeaponView weapon) {
      return weapon.physics() instanceof AirRocketPhysics physics ? physics : null;
   }

   private static record SolveFrame(
      Vector3d selfPosition, Vector3d targetPosition, Vector3d horizontalFront, Vector3d relXz, Vector3d targetVelocityXz, double along, double targetDistance
   ) {
      @NotNull
      private static AirBallisticWeaponSolver.SolveFrame capture(@NotNull AirIntentContext context, @NotNull INonNullAITarget target) {
         Vector3d selfPosition = new Vector3d(context.sense().position());
         Vector3d targetPosition = new Vector3d(target.position());
         Vector3d front = VecMath.normalizeOrDefault(context.sense().front(), context.sense().velocity());
         Vector3d horizontalFront = VecMath.horizontalizeOrDefault(front, context.sense().velocity());
         Vector3d relXz = targetPosition.sub(selfPosition, new Vector3d()).setComponent(1, 0.0);
         Vector3d targetVelocityXz = new Vector3d(target.velocity()).setComponent(1, 0.0);
         double along = new Vector3d(targetPosition).sub(selfPosition, new Vector3d()).dot(front);
         double targetDistance = new Vector3d(targetPosition).distance(selfPosition);
         return new AirBallisticWeaponSolver.SolveFrame(selfPosition, targetPosition, horizontalFront, relXz, targetVelocityXz, along, targetDistance);
      }
   }
}
