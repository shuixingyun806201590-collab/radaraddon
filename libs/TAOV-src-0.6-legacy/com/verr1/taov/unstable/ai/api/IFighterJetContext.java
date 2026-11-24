package com.verr1.taov.unstable.ai.api;

import org.joml.Vector3dc;

public interface IFighterJetContext extends IAirContext {
   double shootTolerance();

   void fireAt(Vector3dc var1);

   Vector3dc getTargetPosition();

   Vector3dc getTargetVelocity();

   double cruiseRadius();

   default boolean noTarget() {
      return false;
   }

   default Vector3dc getCruiseTarget() {
      return this.getTargetPosition();
   }
}
