package com.verr1.taov.experimental_ai.navigation.service.tracking;

public record AirPathTrackingSpec(double lookaheadDistance, double waypointReachDistance, double corridorRadius) {
   public AirPathTrackingSpec(double lookaheadDistance, double waypointReachDistance, double corridorRadius) {
      lookaheadDistance = Math.max(0.0, lookaheadDistance);
      waypointReachDistance = Math.max(0.0, waypointReachDistance);
      corridorRadius = Math.max(0.0, corridorRadius);
      this.lookaheadDistance = lookaheadDistance;
      this.waypointReachDistance = waypointReachDistance;
      this.corridorRadius = corridorRadius;
   }
}
