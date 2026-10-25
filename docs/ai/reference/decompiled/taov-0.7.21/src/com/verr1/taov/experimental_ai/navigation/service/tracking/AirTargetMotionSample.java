package com.verr1.taov.experimental_ai.navigation.service.tracking;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirTargetMotionSample(long gameTick, Vector3d position, Vector3d velocity) {
   public AirTargetMotionSample(long gameTick, Vector3d position, Vector3d velocity) {
      position = position == null ? new Vector3d() : new Vector3d(position);
      velocity = velocity == null ? new Vector3d() : new Vector3d(velocity);
      this.gameTick = gameTick;
      this.position = position;
      this.velocity = velocity;
   }

   @NotNull
   public static AirTargetMotionSample of(long gameTick, @NotNull Vector3dc position, @NotNull Vector3dc velocity) {
      return new AirTargetMotionSample(gameTick, new Vector3d(position), new Vector3d(velocity));
   }

   public double timeSecondsSince(@NotNull AirTargetMotionSample previous) {
      return Math.max(0.0, (double)(this.gameTick - previous.gameTick()) * 0.05);
   }
}
