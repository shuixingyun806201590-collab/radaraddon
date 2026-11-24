package com.verr1.taov.experimental_ai.navigation.service.sampling;

import org.joml.Vector3d;

public record AirTerrainSamplePoint(double absoluteDistanceAlong, double lateralOffset, Vector3d position, double terrainY) {
   public AirTerrainSamplePoint(double absoluteDistanceAlong, double lateralOffset, Vector3d position, double terrainY) {
      absoluteDistanceAlong = Math.max(0.0, absoluteDistanceAlong);
      position = position == null ? new Vector3d() : new Vector3d(position);
      this.absoluteDistanceAlong = absoluteDistanceAlong;
      this.lateralOffset = lateralOffset;
      this.position = position;
      this.terrainY = terrainY;
   }
}
