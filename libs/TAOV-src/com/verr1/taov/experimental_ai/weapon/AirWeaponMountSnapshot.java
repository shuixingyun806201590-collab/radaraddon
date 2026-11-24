package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirWeaponMountSnapshot(
   Vector3d positionInShip,
   Vector3d basePositionInShip,
   Vector3d tossOffsetInShip,
   Vector3d headingInShip,
   Vector3d baseVelocity,
   Vector3d baseOmega,
   Matrix4dc shipToWorld
) {
   public AirWeaponMountSnapshot(
      Vector3d positionInShip,
      Vector3d basePositionInShip,
      Vector3d tossOffsetInShip,
      Vector3d headingInShip,
      Vector3d baseVelocity,
      Vector3d baseOmega,
      Matrix4dc shipToWorld
   ) {
      positionInShip = copy(positionInShip);
      basePositionInShip = copy(basePositionInShip);
      tossOffsetInShip = copy(tossOffsetInShip);
      headingInShip = copy(headingInShip);
      baseVelocity = copy(baseVelocity);
      baseOmega = copy(baseOmega);
      Matrix4dc var14 = copy(shipToWorld);
      this.positionInShip = positionInShip;
      this.basePositionInShip = basePositionInShip;
      this.tossOffsetInShip = tossOffsetInShip;
      this.headingInShip = headingInShip;
      this.baseVelocity = baseVelocity;
      this.baseOmega = baseOmega;
      this.shipToWorld = var14;
   }

   @NotNull
   public Vector3d position() {
      return this.shipToWorld.transformPosition(this.positionInShip, new Vector3d());
   }

   @NotNull
   public Vector3d basePosition() {
      return this.shipToWorld.transformPosition(this.basePositionInShip, new Vector3d());
   }

   @NotNull
   public Vector3d heading() {
      Vector3d worldHeading = this.shipToWorld.transformDirection(normalizeOrDefault(this.headingInShip, null), new Vector3d());
      return worldHeading.lengthSquared() < 1.0E-8 ? new Vector3d(0.0, 0.0, 1.0) : worldHeading.normalize();
   }

   @NotNull
   public Vector3d offsetInShip() {
      return new Vector3d(this.positionInShip).sub(this.basePositionInShip).add(this.tossOffsetInShip);
   }

   @NotNull
   public Vector3d tossPositionShip() {
      return new Vector3d(this.positionInShip).add(this.tossOffsetInShip);
   }

   @NotNull
   public Vector3d tossPosition() {
      return this.shipToWorld.transformPosition(this.tossPositionShip(), new Vector3d());
   }

   @NotNull
   public Vector3d tossVelocity(@NotNull AirWeaponPhysics physics) {
      return this.tossVelocity(physics.launchEnvelope(), this.headingInShip);
   }

   @NotNull
   public Vector3d tossVelocity(@NotNull AirWeaponPhysics physics, @Nullable Vector3dc directionInShip) {
      return this.tossVelocity(physics.launchEnvelope(), directionInShip);
   }

   @NotNull
   public Vector3d tossVelocity(@NotNull AirLaunchEnvelope launchEnvelope, @Nullable Vector3dc directionInShip) {
      Vector3d direction = normalizeOrDefault(directionInShip, this.headingInShip);
      Vector3d localVelocity = direction.mul(launchEnvelope.muzzleVelocity(), new Vector3d());
      Vector3d worldVelocity = this.shipToWorld.transformDirection(localVelocity, new Vector3d());
      if (launchEnvelope.addShipAngularVelocity()) {
         Vector3d radiusWorld = this.shipToWorld.transformDirection(this.offsetInShip(), new Vector3d());
         worldVelocity.add(this.baseOmega.cross(radiusWorld, new Vector3d()));
      }

      if (launchEnvelope.addShipVelocity()) {
         worldVelocity.add(this.baseVelocity);
      }

      return worldVelocity;
   }

   @NotNull
   private static Vector3d copy(@Nullable Vector3dc value) {
      return value == null ? new Vector3d() : new Vector3d(value);
   }

   @NotNull
   private static Matrix4d copy(@Nullable Matrix4dc value) {
      return value == null ? new Matrix4d() : new Matrix4d(value);
   }

   @NotNull
   private static Vector3d normalizeOrDefault(@Nullable Vector3dc value, @Nullable Vector3dc fallback) {
      if (value != null) {
         Vector3d copy = new Vector3d(value);
         if (copy.lengthSquared() >= 1.0E-8) {
            return copy.normalize();
         }
      }

      if (fallback != null) {
         Vector3d copy = new Vector3d(fallback);
         if (copy.lengthSquared() >= 1.0E-8) {
            return copy.normalize();
         }
      }

      return new Vector3d(0.0, 0.0, 1.0);
   }
}
