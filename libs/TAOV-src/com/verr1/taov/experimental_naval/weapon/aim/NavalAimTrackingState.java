package com.verr1.taov.experimental_naval.weapon.aim;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record NavalAimTrackingState(
   NavalAimTrackingPhase phase, Vector3d lastSolvedDirectionWorld, double lastTimeToImpact, int lockTicks, int failureTicks, String reason
) {
   public NavalAimTrackingState(
      NavalAimTrackingPhase phase, Vector3d lastSolvedDirectionWorld, double lastTimeToImpact, int lockTicks, int failureTicks, String reason
   ) {
      phase = phase == null ? NavalAimTrackingPhase.IDLE : phase;
      lastSolvedDirectionWorld = normalizeOrZero(lastSolvedDirectionWorld);
      lastTimeToImpact = Math.max(0.0, lastTimeToImpact);
      lockTicks = Math.max(0, lockTicks);
      failureTicks = Math.max(0, failureTicks);
      reason = reason != null && !reason.isBlank() ? reason : phase.name().toLowerCase();
      this.phase = phase;
      this.lastSolvedDirectionWorld = lastSolvedDirectionWorld;
      this.lastTimeToImpact = lastTimeToImpact;
      this.lockTicks = lockTicks;
      this.failureTicks = failureTicks;
      this.reason = reason;
   }

   @NotNull
   public static NavalAimTrackingState idle() {
      return new NavalAimTrackingState(NavalAimTrackingPhase.IDLE, new Vector3d(), 0.0, 0, 0, "idle");
   }

   @NotNull
   public Vector3d preferredInitialGuess(@NotNull NavalAimQuery query) {
      return this.lastSolvedDirectionWorld.lengthSquared() >= 1.0E-8 ? new Vector3d(this.lastSolvedDirectionWorld) : query.defaultInitialGuess();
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
