package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirTrackPoint(double timeSeconds, Vector3d position, Vector3d velocity, Vector3d acceleration) {
   public AirTrackPoint(double timeSeconds, Vector3d position, Vector3d velocity, Vector3d acceleration) {
      timeSeconds = Math.max(0.0, timeSeconds);
      position = position == null ? new Vector3d() : new Vector3d(position);
      velocity = velocity == null ? new Vector3d() : new Vector3d(velocity);
      acceleration = acceleration == null ? new Vector3d() : new Vector3d(acceleration);
      this.timeSeconds = timeSeconds;
      this.position = position;
      this.velocity = velocity;
      this.acceleration = acceleration;
   }

   public static AirTrackPoint origin(double timeSeconds) {
      return new AirTrackPoint(timeSeconds, new Vector3d(), new Vector3d(), new Vector3d());
   }

   public double distanceTo(Vector3dc point) {
      return this.position.distance(point);
   }
}
