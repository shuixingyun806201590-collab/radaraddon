package com.verr1.taov.experimental_ai.perception.avoidance;

import com.verr1.taov.foundation.ai.collision.CollisionObject;
import java.util.ArrayList;
import java.util.List;

public record AirAvoidancePerception(
   boolean enabled,
   double frontClearance,
   List<CollisionObject> shipObstacles,
   List<CollisionObject> projectileObstacles,
   List<CollisionObject> environmentObstacles,
   List<AirAvoidanceObstacle> shipObstacleEntries,
   List<AirAvoidanceObstacle> projectileObstacleEntries,
   List<AirAvoidanceObstacle> environmentObstacleEntries,
   double minCurrentTtc,
   double referenceAltitude
) {
   public AirAvoidancePerception(
      boolean enabled,
      double frontClearance,
      List<CollisionObject> shipObstacles,
      List<CollisionObject> projectileObstacles,
      List<CollisionObject> environmentObstacles,
      List<AirAvoidanceObstacle> shipObstacleEntries,
      List<AirAvoidanceObstacle> projectileObstacleEntries,
      List<AirAvoidanceObstacle> environmentObstacleEntries,
      double minCurrentTtc,
      double referenceAltitude
   ) {
      shipObstacles = List.copyOf(shipObstacles == null ? List.of() : shipObstacles);
      projectileObstacles = List.copyOf(projectileObstacles == null ? List.of() : projectileObstacles);
      environmentObstacles = List.copyOf(environmentObstacles == null ? List.of() : environmentObstacles);
      shipObstacleEntries = normalizeEntries(shipObstacleEntries, shipObstacles);
      projectileObstacleEntries = normalizeEntries(projectileObstacleEntries, projectileObstacles);
      environmentObstacleEntries = normalizeEntries(environmentObstacleEntries, environmentObstacles);
      this.enabled = enabled;
      this.frontClearance = frontClearance;
      this.shipObstacles = shipObstacles;
      this.projectileObstacles = projectileObstacles;
      this.environmentObstacles = environmentObstacles;
      this.shipObstacleEntries = shipObstacleEntries;
      this.projectileObstacleEntries = projectileObstacleEntries;
      this.environmentObstacleEntries = environmentObstacleEntries;
      this.minCurrentTtc = minCurrentTtc;
      this.referenceAltitude = referenceAltitude;
   }

   public static AirAvoidancePerception empty() {
      return new AirAvoidancePerception(
         false, Double.POSITIVE_INFINITY, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Double.POSITIVE_INFINITY, 0.0
      );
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

   public List<AirAvoidanceObstacle> obstacleEntries(boolean includeProjectiles, boolean includeEnvironment) {
      List<AirAvoidanceObstacle> merged = new ArrayList<>();
      merged.addAll(this.shipObstacleEntries);
      if (includeProjectiles) {
         merged.addAll(this.projectileObstacleEntries);
      }

      if (includeEnvironment) {
         merged.addAll(this.environmentObstacleEntries);
      }

      return merged;
   }

   public int obstacleCount(boolean includeProjectiles, boolean includeEnvironment) {
      return this.obstacles(includeProjectiles, includeEnvironment).size();
   }

   private static List<AirAvoidanceObstacle> normalizeEntries(List<AirAvoidanceObstacle> entries, List<CollisionObject> fallback) {
      if (entries != null && !entries.isEmpty()) {
         return List.copyOf(entries);
      } else {
         return fallback != null && !fallback.isEmpty()
            ? fallback.stream().map(collision -> AirAvoidanceObstacle.generic(collision, "legacy")).toList()
            : List.of();
      }
   }
}
