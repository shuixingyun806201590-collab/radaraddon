package com.verr1.taov.experimental_ai.navigation.weapon;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.util.WeaponMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirTorpedoPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public final class AirLinearWeaponSolver {
   private AirLinearWeaponSolver() {
   }

   @NotNull
   public static AirWeaponLeadSolution solveTorpedo(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirLinearWeaponLeadProfile profile
   ) {
      AirTorpedoPhysics physics = torpedoPhysics(weapon);
      if (physics == null) {
         return fallback(context, target, profile, "missing_torpedo_physics");
      } else {
         AirLinearWeaponSolver.SolveFrame frame = AirLinearWeaponSolver.SolveFrame.capture(context, target, weapon, physics, profile.predictHitTime());
         double steadyStateVelocity = physics.steadyStateVelocity() * 20.0;
         WeaponMath.RootSolveResult solve = WeaponMath.binaryThenNewtonSolve(
            time -> WeaponMath.torpedoDistanceAtTime(
                     time,
                     frame.horizontalLaunchSpeed(),
                     frame.verticalLaunchSpeed(),
                     steadyStateVelocity,
                     frame.deltaYToSurface(),
                     physics.drag(),
                     physics.gravity()
                  )
                  - frame.meetDistance(),
            0.0,
            profile.predictHitTime(),
            profile.binaryTolerance(),
            profile.numericTolerance(),
            profile.numericGradientStep(),
            profile.binaryMaxIterations(),
            profile.numericMaxIterations()
         );
         if (!"valid".equals(solve.status())) {
            return fallback(context, target, profile, solve.status());
         } else {
            double travelDistance = WeaponMath.torpedoDistanceAtTime(
               solve.value(),
               frame.horizontalLaunchSpeed(),
               frame.verticalLaunchSpeed(),
               steadyStateVelocity,
               frame.deltaYToSurface(),
               physics.drag(),
               physics.gravity()
            );
            return fromSolvedTime(frame, target, weapon, profile, solve.value(), travelDistance, "linear_torpedo");
         }
      }
   }

   @NotNull
   public static AirWeaponLeadSolution solveBouncer(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirLinearWeaponLeadProfile profile
   ) {
      AirBallisticPhysics physics = ballisticPhysics(weapon);
      if (physics == null) {
         return fallback(context, target, profile, "missing_bouncer_physics");
      } else {
         AirLinearWeaponSolver.SolveFrame frame = AirLinearWeaponSolver.SolveFrame.capture(context, target, weapon, physics, profile.predictHitTime());
         WeaponMath.RootSolveResult solve = WeaponMath.binaryThenNewtonSolve(
            time -> WeaponMath.bouncerDistanceAtTime(
                     time, frame.horizontalLaunchSpeed(), frame.verticalLaunchSpeed(), frame.deltaYToSurface(), physics.drag(), physics.gravity()
                  )
                  - frame.meetDistance(),
            0.0,
            profile.predictHitTime(),
            profile.binaryTolerance(),
            profile.numericTolerance(),
            profile.numericGradientStep(),
            profile.binaryMaxIterations(),
            profile.numericMaxIterations()
         );
         if (!"valid".equals(solve.status())) {
            return fallback(context, target, profile, solve.status());
         } else {
            double travelDistance = WeaponMath.bouncerDistanceAtTime(
               solve.value(), frame.horizontalLaunchSpeed(), frame.verticalLaunchSpeed(), frame.deltaYToSurface(), physics.drag(), physics.gravity()
            );
            return fromSolvedTime(frame, target, weapon, profile, solve.value(), travelDistance, "linear_bouncer");
         }
      }
   }

   @NotNull
   private static AirWeaponLeadSolution fromSolvedTime(
      @NotNull AirLinearWeaponSolver.SolveFrame frame,
      @NotNull INonNullAITarget target,
      @NotNull AirWeaponView weapon,
      @NotNull AirLinearWeaponLeadProfile profile,
      double solvedTime,
      double travelDistance,
      @NotNull String reason
   ) {
      Vector3d preciseMeetXz = new Vector3d(frame.relXz()).fma(solvedTime, frame.targetVelocityXz());
      Vector3d selfToImpact = VecMath.normalizeOrDefault(new Vector3d(preciseMeetXz.x(), 0.0, preciseMeetXz.z()), frame.horizontalFront());
      Vector3d leadReferencePoint = new Vector3d(target.position()).fma(solvedTime, frame.targetVelocityXz()).setComponent(1, target.position().y());
      Vector3d projectileImpact = new Vector3d(frame.tossPosition())
         .fma(Math.max(0.0, travelDistance), frame.horizontalFront())
         .setComponent(1, target.position().y());
      Vector3d projectileImpactXz = new Vector3d(projectileImpact).sub(frame.tossPosition()).setComponent(1, 0.0);
      Vector3d interceptError = projectileImpactXz.sub(preciseMeetXz, new Vector3d());
      Vector3d axisComponent = VecMath.projection(interceptError, frame.horizontalFront());
      Vector3d lateralComponent = interceptError.sub(axisComponent, new Vector3d());
      double axisError = axisComponent.length();
      double lateralError = lateralComponent.length();
      double alongFront = preciseMeetXz.dot(frame.horizontalFront());
      boolean releaseWindow = alongFront > 0.0
         && axisError <= profile.releaseDistanceTolerance()
         && lateralError <= profile.releaseLateralTolerance()
         && weapon.readiness().cooldownTicks() <= 0
         && weapon.readiness().remain() > 0;
      return new AirWeaponLeadSolution(selfToImpact, projectileImpact, leadReferencePoint, solvedTime, axisError, lateralError, releaseWindow, true, reason);
   }

   @NotNull
   private static AirWeaponLeadSolution fallback(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirLinearWeaponLeadProfile profile, @NotNull String reason
   ) {
      AirLinearWeaponSolver.SolveFrame frame = AirLinearWeaponSolver.SolveFrame.capture(context, target, null, null, profile.predictHitTime());
      return new AirWeaponLeadSolution(
         frame.guidanceDirection(),
         new Vector3d(target.position()).fma(frame.predictHitTime(), frame.targetVelocityXz()).setComponent(1, target.position().y()),
         new Vector3d(target.position()).fma(frame.predictHitTime(), frame.targetVelocityXz()).setComponent(1, target.position().y()),
         frame.predictHitTime(),
         Double.POSITIVE_INFINITY,
         Double.POSITIVE_INFINITY,
         false,
         false,
         reason
      );
   }

   @Nullable
   private static AirTorpedoPhysics torpedoPhysics(@NotNull AirWeaponView weapon) {
      return weapon.physics() instanceof AirTorpedoPhysics physics ? physics : null;
   }

   @Nullable
   private static AirBallisticPhysics ballisticPhysics(@NotNull AirWeaponView weapon) {
      return weapon.physics() instanceof AirBallisticPhysics physics ? physics : null;
   }

   private static record SolveFrame(
      Vector3d tossPosition,
      Vector3d horizontalFront,
      Vector3d relXz,
      Vector3d targetVelocityXz,
      Vector3d guidanceDirection,
      Vector3d meetXz,
      double meetDistance,
      double along,
      double horizontalLaunchSpeed,
      double verticalLaunchSpeed,
      double deltaYToSurface,
      double predictHitTime
   ) {
      @NotNull
      private static AirLinearWeaponSolver.SolveFrame capture(
         @NotNull AirIntentContext context,
         @NotNull INonNullAITarget target,
         @Nullable AirWeaponView weapon,
         @Nullable AirWeaponPhysics physics,
         double predictHitTime
      ) {
         Vector3d selfPosition = new Vector3d(context.sense().position());
         Vector3d targetPosition = new Vector3d(target.position());
         Vector3d front = VecMath.normalizeOrDefault(context.sense().front(), context.sense().velocity());
         Vector3d horizontalFront = VecMath.horizontalizeOrDefault(front, context.sense().velocity());
         Vector3d tossPosition = weapon == null ? new Vector3d(selfPosition) : weapon.mount().tossPosition();
         Vector3d relXz = targetPosition.sub(tossPosition, new Vector3d()).setComponent(1, 0.0);
         Vector3d targetVelocityXz = new Vector3d(target.velocity()).setComponent(1, 0.0);
         Vector3d meetXz = new Vector3d(relXz).fma(predictHitTime, targetVelocityXz);
         Vector3d guidanceDirection = VecMath.normalizeOrDefault(new Vector3d(meetXz.x(), 0.0, meetXz.z()), horizontalFront);
         Vector3d launchVelocity = weapon != null && physics != null ? weapon.mount().tossVelocity(physics) : new Vector3d(context.sense().velocity());
         return new AirLinearWeaponSolver.SolveFrame(
            tossPosition,
            horizontalFront,
            relXz,
            targetVelocityXz,
            guidanceDirection,
            meetXz,
            meetXz.length(),
            targetPosition.sub(selfPosition, new Vector3d()).dot(front),
            Math.sqrt(launchVelocity.x() * launchVelocity.x() + launchVelocity.z() * launchVelocity.z()),
            launchVelocity.y(),
            context.sense().surfaceHeight() - tossPosition.y(),
            predictHitTime
         );
      }
   }
}
