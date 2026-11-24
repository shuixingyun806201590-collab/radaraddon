package com.verr1.taov.experimental_naval.weapon.aim;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record NavalAimSolution(
   NavalAimSolveTier tier,
   NavalAimSolveStatus status,
   Vector3d aimDirectionWorld,
   Vector3d projectileVelocityWorld,
   double timeToImpact,
   double speedResidual,
   double spatialResidual,
   String reason
) {
   public NavalAimSolution(
      NavalAimSolveTier tier,
      NavalAimSolveStatus status,
      Vector3d aimDirectionWorld,
      Vector3d projectileVelocityWorld,
      double timeToImpact,
      double speedResidual,
      double spatialResidual,
      String reason
   ) {
      tier = tier == null ? NavalAimSolveTier.NONE : tier;
      status = status == null ? NavalAimSolveStatus.INVALID : status;
      aimDirectionWorld = normalizeOrZero(aimDirectionWorld);
      projectileVelocityWorld = copy(projectileVelocityWorld);
      timeToImpact = Math.max(0.0, timeToImpact);
      speedResidual = Math.max(0.0, speedResidual);
      spatialResidual = Math.max(0.0, spatialResidual);
      reason = reason != null && !reason.isBlank() ? reason : status.name().toLowerCase();
      this.tier = tier;
      this.status = status;
      this.aimDirectionWorld = aimDirectionWorld;
      this.projectileVelocityWorld = projectileVelocityWorld;
      this.timeToImpact = timeToImpact;
      this.speedResidual = speedResidual;
      this.spatialResidual = spatialResidual;
      this.reason = reason;
   }

   @NotNull
   public static NavalAimSolution empty(@NotNull NavalAimSolveTier tier, @NotNull String reason) {
      return new NavalAimSolution(
         tier, NavalAimSolveStatus.INVALID, new Vector3d(), new Vector3d(), 0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, reason
      );
   }

   public boolean isUsable() {
      return this.status.isUsable() && this.aimDirectionWorld.lengthSquared() >= 1.0E-8;
   }

   @NotNull
   private static Vector3d copy(@Nullable Vector3dc value) {
      return value == null ? new Vector3d() : new Vector3d(value);
   }

   @NotNull
   private static Vector3d normalizeOrZero(@Nullable Vector3dc value) {
      if (value == null) {
         return new Vector3d();
      } else {
         Vector3d copy = new Vector3d(value);
         return copy.lengthSquared() < 1.0E-8 ? new Vector3d() : copy.normalize();
      }
   }
}
