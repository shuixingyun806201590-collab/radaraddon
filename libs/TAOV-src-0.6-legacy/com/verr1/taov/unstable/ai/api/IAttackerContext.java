package com.verr1.taov.unstable.ai.api;

import org.joml.Vector3dc;

public interface IAttackerContext extends IAirContext {
   double cruiseRadius();

   void fireAt(Vector3dc var1);

   double strikeDistance();

   double strikeEndHeight();

   double enterMinPitch();

   double enterMaxPitch();

   @Override
   IAirController controller();

   double shootTolerance();

   double fireCooldown();

   Vector3dc getCruiseTarget();

   Vector3dc getGroundTarget();

   Vector3dc getGroundTargetVelocity();

   Vector3dc getAirTarget();

   Vector3dc getAirTargetVelocity();

   @Override
   Vector3dc getHeading();

   boolean noGroundTarget();

   boolean hasAirThreat();
}
