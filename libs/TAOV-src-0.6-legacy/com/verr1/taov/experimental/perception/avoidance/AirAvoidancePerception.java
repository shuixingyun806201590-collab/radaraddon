package com.verr1.taov.experimental.perception.avoidance;

import com.verr1.taov.foundation.ai.collision.CollisionObject;
import java.util.ArrayList;
import java.util.List;

public record AirAvoidancePerception(
   boolean enabled,
   double frontClearance,
   List<CollisionObject> shipObstacles,
   List<CollisionObject> projectileObstacles,
   List<CollisionObject> environmentObstacles,
   double minCurrentTtc
) {
   public AirAvoidancePerception(
      boolean enabled,
      double frontClearance,
      List<CollisionObject> shipObstacles,
      List<CollisionObject> projectileObstacles,
      List<CollisionObject> environmentObstacles,
      double minCurrentTtc
   ) {
      shipObstacles = List.copyOf(shipObstacles);
      projectileObstacles = List.copyOf(projectileObstacles);
      environmentObstacles = List.copyOf(environmentObstacles);
      this.enabled = enabled;
      this.frontClearance = frontClearance;
      this.shipObstacles = shipObstacles;
      this.projectileObstacles = projectileObstacles;
      this.environmentObstacles = environmentObstacles;
      this.minCurrentTtc = minCurrentTtc;
   }

   public static AirAvoidancePerception empty() {
      return new AirAvoidancePerception(false, Double.POSITIVE_INFINITY, List.of(), List.of(), List.of(), Double.POSITIVE_INFINITY);
   }

   public List<CollisionObject> obstacles(boolean includeProjectiles, boolean includeEnvironment) {
      List<CollisionObject> merged = new ArrayList<>();
      merged.addAll(this.shipObstacles);
      if (includeProjectiles) {
         merged.addAll(this.projectileObstacles);
      }

      if (includeEnvironment) {
         merged.addAll(this.environmentObstacles);
      }

      return merged;
   }

   public int obstacleCount(boolean includeProjectiles, boolean includeEnvironment) {
      return this.obstacles(includeProjectiles, includeEnvironment).size();
   }
}
