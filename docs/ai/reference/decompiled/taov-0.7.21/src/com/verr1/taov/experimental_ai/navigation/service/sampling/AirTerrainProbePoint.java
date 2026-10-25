package com.verr1.taov.experimental_ai.navigation.service.sampling;

import org.joml.Vector3d;

public record AirTerrainProbePoint(Vector3d position, double yawRad, double distanceAlong) {
   public AirTerrainProbePoint(Vector3d position, double yawRad, double distanceAlong) {
      position = position == null ? new Vector3d() : new Vector3d(position);
      distanceAlong = Math.max(0.0, distanceAlong);
      this.position = position;
      this.yawRad = yawRad;
      this.distanceAlong = distanceAlong;
   }
}
