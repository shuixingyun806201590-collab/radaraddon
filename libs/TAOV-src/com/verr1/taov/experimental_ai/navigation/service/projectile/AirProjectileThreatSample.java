package com.verr1.taov.experimental_ai.navigation.service.projectile;

import org.joml.Vector3d;

public record AirProjectileThreatSample(double ttc, double closestApproach, Vector3d position, Vector3d velocity, double radius) {
   public AirProjectileThreatSample(double ttc, double closestApproach, Vector3d position, Vector3d velocity, double radius) {
      ttc = Math.max(0.0, ttc);
      closestApproach = Math.max(0.0, closestApproach);
      position = position == null ? new Vector3d() : new Vector3d(position);
      velocity = velocity == null ? new Vector3d() : new Vector3d(velocity);
      radius = Math.max(0.0, radius);
      this.ttc = ttc;
      this.closestApproach = closestApproach;
      this.position = position;
      this.velocity = velocity;
      this.radius = radius;
   }
}
