package com.verr1.controlcraft.foundation.data;

import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.utils.CCUtils;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.impl.game.ships.PhysShipImpl;

public record ShipPhysics(
   Vector3dc velocity,
   Vector3dc omega,
   Vector3dc position,
   Vector3dc positionInShip,
   Quaterniondc quaternion,
   Matrix3dc inertiaTensor,
   Matrix3dc rotationMatrix,
   Matrix4dc s2wTransform,
   Matrix4dc w2sTransform,
   double mass,
   double scale,
   Long ID
) {
   public static ShipPhysics EMPTY = new ShipPhysics(
      new Vector3d(),
      new Vector3d(),
      new Vector3d(),
      new Vector3d(),
      new Quaterniond(),
      new Matrix3d(),
      new Matrix3d(),
      new Matrix4d(),
      new Matrix4d(),
      0.0,
      1.0,
      -1L
   );

   public static ShipPhysics of(@Nullable PhysShip ship_) {
      if (ship_ == null) {
         return EMPTY;
      } else {
         PhysShipWrapper ship = new PhysShipWrapper((PhysShipImpl)ship_);
         return new ShipPhysics(
            new Vector3d(ship.getVelocity()),
            new Vector3d(ship.getAngularVelocity()),
            new Vector3d(ship.getTransform().getPositionInWorld()),
            new Vector3d(ship.getTransform().getPositionInShip()),
            new Quaterniond(ship.getTransform().getShipToWorldRotation()),
            new Matrix3d(ship.getMomentOfInertia()),
            new Matrix3d(ship.getTransform().getShipToWorld()),
            new Matrix4d(ship.getTransform().getShipToWorld()),
            new Matrix4d(ship.getTransform().getWorldToShip()),
            ship.getMass(),
            ship.getTransform().getShipToWorldScaling().get(0),
            ship.getId()
         );
      }
   }

   public static ShipPhysics of(@Nullable ServerShip ship) {
      return ship == null
         ? EMPTY
         : new ShipPhysics(
            new Vector3d(ship.getVelocity()),
            new Vector3d(ship.getOmega()),
            new Vector3d(ship.getTransform().getPositionInWorld()),
            new Vector3d(ship.getTransform().getPositionInShip()),
            new Quaterniond(ship.getTransform().getShipToWorldRotation()),
            new Matrix3d(ship.getInertiaData().getMomentOfInertiaTensor()),
            new Matrix3d(ship.getTransform().getShipToWorld()),
            new Matrix4d(ship.getTransform().getShipToWorld()),
            new Matrix4d(ship.getTransform().getWorldToShip()),
            ship.getInertiaData().getMass(),
            ship.getTransform().getShipToWorldScaling().get(0),
            ship.getId()
         );
   }

   public static ShipPhysics of(@Nullable Ship ship) {
      return ship == null
         ? EMPTY
         : new ShipPhysics(
            new Vector3d(ship.getVelocity()),
            new Vector3d(ship.getOmega()),
            new Vector3d(ship.getTransform().getPositionInWorld()),
            new Vector3d(ship.getTransform().getPositionInShip()),
            new Quaterniond(ship.getTransform().getShipToWorldRotation()),
            new Matrix3d(),
            new Matrix3d(ship.getTransform().getShipToWorld()),
            new Matrix4d(ship.getTransform().getShipToWorld()),
            new Matrix4d(ship.getTransform().getWorldToShip()),
            1.0,
            ship.getTransform().getShipToWorldScaling().get(0),
            ship.getId()
         );
   }

   public Map<String, Object> toLua() {
      return Map.of(
         "velocity",
         CCUtils.dumpVec3(this.velocity()),
         "omega",
         CCUtils.dumpVec3(this.omega()),
         "position",
         CCUtils.dumpVec3(this.position()),
         "positionInShip",
         CCUtils.dumpVec3(this.positionInShip()),
         "quaternion",
         CCUtils.dumpVec4(this.quaternion()),
         "up",
         CCUtils.dumpVec3(this.quaternion().transform(new Vector3d(0.0, 1.0, 0.0))),
         "mass",
         this.mass(),
         "inertia",
         this.inertiaTensor().m00(),
         "id",
         this.ID()
      );
   }
}
