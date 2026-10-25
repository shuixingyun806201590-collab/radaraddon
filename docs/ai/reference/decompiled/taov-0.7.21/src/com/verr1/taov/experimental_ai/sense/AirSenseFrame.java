package com.verr1.taov.experimental_ai.sense;

import com.verr1.taov.foundation.ai.context.IWorld;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirSenseFrame(
   long gameTick,
   IWorld world,
   Vector3dc velocity,
   Vector3dc angularVelocity,
   Vector3dc position,
   Vector3dc front,
   Vector3dc left,
   Quaterniondc quaternionToWorld,
   double surfaceHeight,
   double idealSpeed
) {
   private static final AirSenseFrame EMPTY = new AirSenseFrame(
      0L, null, new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d(0.0, 0.0, 1.0), new Vector3d(-1.0, 0.0, 0.0), new Quaterniond(), 0.0, 0.0
   );

   public double speed() {
      return this.velocity == null ? 0.0 : this.velocity.length();
   }

   public double altitude() {
      return this.position == null ? 0.0 : this.position.y() - this.surfaceHeight;
   }

   public static AirSenseFrame empty() {
      return EMPTY;
   }
}
