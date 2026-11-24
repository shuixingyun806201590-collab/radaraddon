package com.verr1.taov.experimental.sense;

import org.joml.Vector3d;

public record AirSenseFrame(long gameTick, Vector3d position, Vector3d velocity, Vector3d front, double altitude, double speed, double idealSpeed) {
   public static AirSenseFrame empty() {
      return new AirSenseFrame(0L, new Vector3d(), new Vector3d(), new Vector3d(0.0, 0.0, 1.0), 0.0, 0.0, 0.0);
   }
}
