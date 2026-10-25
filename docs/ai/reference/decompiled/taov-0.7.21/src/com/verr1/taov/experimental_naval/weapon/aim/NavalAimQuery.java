package com.verr1.taov.experimental_naval.weapon.aim;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record NavalAimQuery(
   String queryKey,
   long sampledGameTick,
   Vector3d shooterPositionWorld,
   Vector3d extraVelocityWorld,
   Vector3d targetPositionWorld,
   Vector3d targetVelocityWorld,
   Vector3d currentAimDirectionWorld,
   double muzzleSpeed,
   double dragCoefficient,
   double gravity
) {
   public NavalAimQuery(
      String queryKey,
      long sampledGameTick,
      Vector3d shooterPositionWorld,
      Vector3d extraVelocityWorld,
      Vector3d targetPositionWorld,
      Vector3d targetVelocityWorld,
      Vector3d currentAimDirectionWorld,
      double muzzleSpeed,
      double dragCoefficient,
      double gravity
   ) {
      queryKey = queryKey != null && !queryKey.isBlank() ? queryKey : "unnamed_query";
      sampledGameTick = Math.max(0L, sampledGameTick);
      shooterPositionWorld = copy(shooterPositionWorld);
      extraVelocityWorld = copy(extraVelocityWorld);
      targetPositionWorld = copy(targetPositionWorld);
      targetVelocityWorld = copy(targetVelocityWorld);
      currentAimDirectionWorld = normalizeOrZero(currentAimDirectionWorld);
      muzzleSpeed = Math.max(0.0, muzzleSpeed);
      dragCoefficient = Math.max(0.0, dragCoefficient);
      this.queryKey = queryKey;
      this.sampledGameTick = sampledGameTick;
      this.shooterPositionWorld = shooterPositionWorld;
      this.extraVelocityWorld = extraVelocityWorld;
      this.targetPositionWorld = targetPositionWorld;
      this.targetVelocityWorld = targetVelocityWorld;
      this.currentAimDirectionWorld = currentAimDirectionWorld;
      this.muzzleSpeed = muzzleSpeed;
      this.dragCoefficient = dragCoefficient;
      this.gravity = gravity;
   }

   public boolean isValid() {
      return this.muzzleSpeed > 1.0E-6;
   }

   @NotNull
   public Vector3d relativeTargetPosition() {
      return this.targetPositionWorld.sub(this.shooterPositionWorld, new Vector3d());
   }

   @NotNull
   public Vector3d defaultInitialGuess() {
      if (this.currentAimDirectionWorld.lengthSquared() >= 1.0E-8) {
         return new Vector3d(this.currentAimDirectionWorld);
      } else {
         Vector3d towardTarget = this.relativeTargetPosition();
         return towardTarget.lengthSquared() >= 1.0E-8 ? towardTarget.normalize() : new Vector3d(0.0, 0.0, 1.0);
      }
   }

   public double angleToCurrentAim(@Nullable Vector3dc desiredDirection) {
      if (desiredDirection != null && !(desiredDirection.lengthSquared() < 1.0E-8)) {
         Vector3d current = this.defaultInitialGuess();
         Vector3d desired = new Vector3d(desiredDirection).normalize();
         return current.angle(desired);
      } else {
         return Math.PI;
      }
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
