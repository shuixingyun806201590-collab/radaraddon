package com.verr1.taov.experimental_naval.weapon.order;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;

public record NavalTargetTrack(String targetKey, long sampledGameTick, Vector3d position, Vector3d velocity, Vector3d acceleration, AABBd bounds) {
   public NavalTargetTrack(String targetKey, long sampledGameTick, Vector3d position, Vector3d velocity, Vector3d acceleration, AABBd bounds) {
      targetKey = targetKey != null && !targetKey.isBlank() ? targetKey : "unnamed_target";
      sampledGameTick = Math.max(0L, sampledGameTick);
      position = copy(position);
      velocity = copy(velocity);
      acceleration = copy(acceleration);
      bounds = copy(bounds);
      this.targetKey = targetKey;
      this.sampledGameTick = sampledGameTick;
      this.position = position;
      this.velocity = velocity;
      this.acceleration = acceleration;
      this.bounds = bounds;
   }

   @NotNull
   public static NavalTargetTrack empty() {
      return new NavalTargetTrack("empty", 0L, new Vector3d(), new Vector3d(), new Vector3d(), new AABBd());
   }

   public boolean isEmpty() {
      return this.sampledGameTick <= 0L || "empty".equals(this.targetKey);
   }

   @NotNull
   private static Vector3d copy(@Nullable Vector3dc value) {
      return value == null ? new Vector3d() : new Vector3d(value);
   }

   @NotNull
   private static AABBd copy(@Nullable AABBdc value) {
      return value == null ? new AABBd() : new AABBd(value);
   }
}
