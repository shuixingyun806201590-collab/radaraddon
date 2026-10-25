package com.verr1.taov.experimental_ai.perception.avoidance;

import com.verr1.taov.foundation.ai.collision.CollisionObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public record AirAvoidanceObstacle(CollisionObject collision, AirAvoidanceObstacleKind kind, String sourceKey, long shipId) {
   public AirAvoidanceObstacle(CollisionObject collision, AirAvoidanceObstacleKind kind, String sourceKey, long shipId) {
      collision = collision == null ? CollisionObject.EMPTY : collision;
      kind = kind == null ? AirAvoidanceObstacleKind.UNKNOWN : kind;
      sourceKey = sourceKey == null ? "" : sourceKey;
      this.collision = collision;
      this.kind = kind;
      this.sourceKey = sourceKey;
      this.shipId = shipId;
   }

   @NotNull
   public static AirAvoidanceObstacle ship(@NotNull CollisionObject collision, long shipId) {
      return new AirAvoidanceObstacle(collision, AirAvoidanceObstacleKind.SHIP, "ship:" + shipId, shipId);
   }

   @NotNull
   public static AirAvoidanceObstacle projectile(@NotNull CollisionObject collision, @Nullable String sourceKey) {
      return new AirAvoidanceObstacle(collision, AirAvoidanceObstacleKind.PROJECTILE, sourceKey, -1L);
   }

   @NotNull
   public static AirAvoidanceObstacle environment(@NotNull CollisionObject collision, @Nullable String sourceKey) {
      return new AirAvoidanceObstacle(collision, AirAvoidanceObstacleKind.ENVIRONMENT, sourceKey, -1L);
   }

   @NotNull
   public static AirAvoidanceObstacle generic(@NotNull CollisionObject collision, @Nullable String sourceKey) {
      return new AirAvoidanceObstacle(collision, AirAvoidanceObstacleKind.UNKNOWN, sourceKey, -1L);
   }

   @NotNull
   public CollisionObject scaledRadius(double scale) {
      double clampedScale = Math.max(0.0, scale);
      return CollisionObject.of(new Vector3d(this.collision.position()), new Vector3d(this.collision.velocity()), this.collision.radius() * clampedScale);
   }

   public boolean isTargetShip(long targetShipId) {
      return targetShipId > 0L && this.shipId == targetShipId && this.kind == AirAvoidanceObstacleKind.SHIP;
   }
}
