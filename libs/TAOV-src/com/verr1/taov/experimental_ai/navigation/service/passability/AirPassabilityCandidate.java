package com.verr1.taov.experimental_ai.navigation.service.passability;

import org.joml.Vector3d;

public record AirPassabilityCandidate(
   double yawOffsetRad,
   Vector3d direction,
   AirPassabilitySeverity severity,
   double obstacleDistanceAhead,
   double firstTerrainRiseDistanceAlong,
   double terrainAboveFraction,
   double requiredClimbSlope,
   double score,
   String reason
) {
   public AirPassabilityCandidate(
      double yawOffsetRad,
      Vector3d direction,
      AirPassabilitySeverity severity,
      double obstacleDistanceAhead,
      double firstTerrainRiseDistanceAlong,
      double terrainAboveFraction,
      double requiredClimbSlope,
      double score,
      String reason
   ) {
      direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
      if (direction.lengthSquared() < 1.0E-8) {
         direction.set(0.0, 0.0, 1.0);
      } else {
         direction.normalize();
      }

      severity = severity == null ? AirPassabilitySeverity.BLOCKED : severity;
      obstacleDistanceAhead = Math.max(0.0, obstacleDistanceAhead);
      firstTerrainRiseDistanceAlong = Math.max(0.0, firstTerrainRiseDistanceAlong);
      terrainAboveFraction = Math.max(0.0, Math.min(1.0, terrainAboveFraction));
      requiredClimbSlope = Math.max(0.0, requiredClimbSlope);
      reason = reason == null ? "unknown" : reason;
      this.yawOffsetRad = yawOffsetRad;
      this.direction = direction;
      this.severity = severity;
      this.obstacleDistanceAhead = obstacleDistanceAhead;
      this.firstTerrainRiseDistanceAlong = firstTerrainRiseDistanceAlong;
      this.terrainAboveFraction = terrainAboveFraction;
      this.requiredClimbSlope = requiredClimbSlope;
      this.score = score;
      this.reason = reason;
   }

   public boolean usable() {
      return this.severity.usable();
   }
}
