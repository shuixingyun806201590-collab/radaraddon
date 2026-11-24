package com.verr1.taov.foundation.ai.pathing.dwa.space;

import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public class PhysTransform implements ShipTransform {
   private final Vector3d position = new Vector3d();
   private final Quaterniond s2w = new Quaterniond();

   public Vector3d getMutablePosition() {
      return this.position;
   }

   public Quaterniond getMutableQuaternion() {
      return this.s2w;
   }

   @NotNull
   public Vector3dc getPositionInShip() {
      return new Vector3d();
   }

   @NotNull
   public Vector3dc getPositionInWorld() {
      return this.position;
   }

   @NotNull
   public Quaterniondc getShipToWorldRotation() {
      return this.s2w;
   }

   @NotNull
   public Vector3dc getShipToWorldScaling() {
      return new Vector3d(1.0, 1.0, 1.0);
   }

   @NotNull
   public Matrix4dc getShipToWorld() {
      return new Matrix4d().rotate(this.s2w).setTranslation(this.position);
   }

   @NotNull
   public Matrix4dc getWorldToShip() {
      return this.getShipToWorld().invert(new Matrix4d());
   }

   @NotNull
   public Vector3d transformDirectionNoScalingFromShipToWorld(@NotNull Vector3dc vector3dc, @NotNull Vector3d vector3d) {
      throw new UnsupportedOperationException();
   }

   @NotNull
   public Vector3d transformDirectionNoScalingFromWorldToShip(@NotNull Vector3dc vector3dc, @NotNull Vector3d vector3d) {
      throw new UnsupportedOperationException();
   }

   @NotNull
   public AABBdc createEmptyAABB() {
      return new AABBd();
   }
}
