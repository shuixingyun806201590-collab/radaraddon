package com.verr1.taov.experimental_ai.navigation.service.waiting;

import org.joml.Vector3d;

public record AirWaitingManeuverResult(
   String maneuverKey, String typeId, Vector3d solvedTravelDirection, Vector3d solvedAimDirection, double solvedSpeed, boolean stable, String reason
) {
   public AirWaitingManeuverResult(
      String maneuverKey, String typeId, Vector3d solvedTravelDirection, Vector3d solvedAimDirection, double solvedSpeed, boolean stable, String reason
   ) {
      maneuverKey = maneuverKey == null ? "" : maneuverKey;
      typeId = typeId == null ? "unknown" : typeId;
      solvedTravelDirection = solvedTravelDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(solvedTravelDirection);
      solvedAimDirection = solvedAimDirection == null ? new Vector3d(solvedTravelDirection) : new Vector3d(solvedAimDirection);
      solvedSpeed = Math.max(0.0, solvedSpeed);
      reason = reason == null ? "unknown" : reason;
      this.maneuverKey = maneuverKey;
      this.typeId = typeId;
      this.solvedTravelDirection = solvedTravelDirection;
      this.solvedAimDirection = solvedAimDirection;
      this.solvedSpeed = solvedSpeed;
      this.stable = stable;
      this.reason = reason;
   }
}
