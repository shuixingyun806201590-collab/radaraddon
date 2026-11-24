package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import org.joml.Vector3d;

public record AirAvoidanceObstacleSample(double distanceAlong, double absoluteDistanceAlong, double lateralOffset, Vector3d position, double yawRad) {
   public AirAvoidanceObstacleSample(double distanceAlong, double absoluteDistanceAlong, double lateralOffset, Vector3d position, double yawRad) {
      distanceAlong = Math.max(0.0, distanceAlong);
      absoluteDistanceAlong = Math.max(0.0, absoluteDistanceAlong);
      position = position == null ? new Vector3d() : new Vector3d(position);
      this.distanceAlong = distanceAlong;
      this.absoluteDistanceAlong = absoluteDistanceAlong;
      this.lateralOffset = lateralOffset;
      this.position = position;
      this.yawRad = yawRad;
   }
}
