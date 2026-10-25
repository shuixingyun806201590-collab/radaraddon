package com.verr1.taov.experimental_ai.navigation.service.waiting;

import org.joml.Vector3d;

public record AirHoldHeadingSpec(Vector3d desiredDirection, double desiredSpeed, boolean horizontalOnly) implements AirWaitingManeuverSpec {
   public AirHoldHeadingSpec(Vector3d desiredDirection, double desiredSpeed, boolean horizontalOnly) {
      desiredDirection = desiredDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(desiredDirection);
      desiredSpeed = Math.max(0.0, desiredSpeed);
      this.desiredDirection = desiredDirection;
      this.desiredSpeed = desiredSpeed;
      this.horizontalOnly = horizontalOnly;
   }

   @Override
   public String typeId() {
      return "hold_heading";
   }
}
