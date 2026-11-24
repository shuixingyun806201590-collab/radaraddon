package com.verr1.taov.foundation.vs;

import org.joml.Matrix3dc;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public interface IPhysObject {
   double getMass();

   Matrix3dc getMomentOfInertia();

   long getId();

   String getSlug();

   void applyInvariantForce(Vector3dc var1);

   void applyRotDependentInvariantForce(Vector3dc var1);

   void applyInvariantTorque(Vector3dc var1);

   void applyInvariantForceToPos(Vector3dc var1, Vector3dc var2);

   void applyRotDependentForceToPos(Vector3dc var1, Vector3dc var2);

   ShipTransform getTransform();

   ShipTransform getPrevTickTransform();

   AABBdc getWorldAABB();

   AABBic getShipAABB();

   Vector3dc getVelocity();

   Vector3dc getOmega();

   Vector3dc getAngularVelocity();
}
