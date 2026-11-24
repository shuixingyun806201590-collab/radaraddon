package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirImmediateShotClosestResult(
   double closestTimeSeconds, Vector3d bulletPosition, AirTrackPoint trackPoint, double missDistance, boolean valid, String reason
) {
   public AirImmediateShotClosestResult(
      double closestTimeSeconds, Vector3d bulletPosition, AirTrackPoint trackPoint, double missDistance, boolean valid, String reason
   ) {
      closestTimeSeconds = Math.max(0.0, closestTimeSeconds);
      bulletPosition = bulletPosition == null ? new Vector3d() : new Vector3d(bulletPosition);
      trackPoint = trackPoint == null ? AirTrackPoint.origin(closestTimeSeconds) : trackPoint;
      missDistance = Math.max(0.0, missDistance);
      reason = reason == null ? "immediate_shot_closest" : reason;
      this.closestTimeSeconds = closestTimeSeconds;
      this.bulletPosition = bulletPosition;
      this.trackPoint = trackPoint;
      this.missDistance = missDistance;
      this.valid = valid;
      this.reason = reason;
   }

   public static AirImmediateShotClosestResult invalid(Vector3dc bulletPosition, AirTrackPoint trackPoint, String reason) {
      return new AirImmediateShotClosestResult(
         trackPoint == null ? 0.0 : trackPoint.timeSeconds(),
         bulletPosition == null ? new Vector3d() : new Vector3d(bulletPosition),
         trackPoint == null ? AirTrackPoint.origin(0.0) : trackPoint,
         Double.POSITIVE_INFINITY,
         false,
         reason
      );
   }
}
