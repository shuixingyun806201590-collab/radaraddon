package com.verr1.taov.experimental_ai.navigation.service.tracking;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuideState;
import org.joml.Vector3d;

public record AirPathTrackingResult(
   String pathKey,
   Vector3d solvedDirection,
   AirGuideState lookaheadState,
   int trackingIndex,
   double corridorError,
   boolean offPath,
   boolean completed,
   String reason
) {
   public AirPathTrackingResult(
      String pathKey,
      Vector3d solvedDirection,
      AirGuideState lookaheadState,
      int trackingIndex,
      double corridorError,
      boolean offPath,
      boolean completed,
      String reason
   ) {
      pathKey = pathKey == null ? "" : pathKey;
      solvedDirection = solvedDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(solvedDirection);
      trackingIndex = Math.max(0, trackingIndex);
      corridorError = Math.max(0.0, corridorError);
      reason = reason == null ? "unknown" : reason;
      this.pathKey = pathKey;
      this.solvedDirection = solvedDirection;
      this.lookaheadState = lookaheadState;
      this.trackingIndex = trackingIndex;
      this.corridorError = corridorError;
      this.offPath = offPath;
      this.completed = completed;
      this.reason = reason;
   }
}
