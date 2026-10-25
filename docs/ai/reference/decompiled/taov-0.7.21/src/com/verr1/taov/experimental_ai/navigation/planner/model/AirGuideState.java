package com.verr1.taov.experimental_ai.navigation.planner.model;

import org.joml.Vector3d;

public record AirGuideState(double x, double y, double z, double yawRad, int cellX, int cellZ, int yawBin, int levelId) {
   public Vector3d position() {
      return new Vector3d(this.x, this.y, this.z);
   }
}
