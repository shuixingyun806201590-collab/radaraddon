package com.verr1.taov.experimental_ai.navigation.service.projectile;

import com.verr1.taov.foundation.ai.collision.CollisionObject;
import java.util.List;
import org.joml.Vector3d;

public record AirProjectileThreatSpec(
   String requestKey,
   long submittedGameTick,
   CollisionObject selfCollision,
   Vector3d currentVelocity,
   Vector3d intendedVelocity,
   List<CollisionObject> projectileObstacles,
   int maxUrgentThreats,
   double threatTtcThreshold,
   double closestApproachThreshold,
   int holdTicks
) {
   public AirProjectileThreatSpec(
      String requestKey,
      long submittedGameTick,
      CollisionObject selfCollision,
      Vector3d currentVelocity,
      Vector3d intendedVelocity,
      List<CollisionObject> projectileObstacles,
      int maxUrgentThreats,
      double threatTtcThreshold,
      double closestApproachThreshold,
      int holdTicks
   ) {
      requestKey = requestKey == null ? "" : requestKey;
      selfCollision = selfCollision == null ? CollisionObject.EMPTY : selfCollision;
      currentVelocity = currentVelocity == null ? new Vector3d() : new Vector3d(currentVelocity);
      intendedVelocity = intendedVelocity == null ? new Vector3d() : new Vector3d(intendedVelocity);
      projectileObstacles = List.copyOf(projectileObstacles == null ? List.of() : projectileObstacles);
      maxUrgentThreats = Math.max(1, maxUrgentThreats);
      threatTtcThreshold = Math.max(0.0, threatTtcThreshold);
      closestApproachThreshold = Math.max(0.0, closestApproachThreshold);
      holdTicks = Math.max(0, holdTicks);
      this.requestKey = requestKey;
      this.submittedGameTick = submittedGameTick;
      this.selfCollision = selfCollision;
      this.currentVelocity = currentVelocity;
      this.intendedVelocity = intendedVelocity;
      this.projectileObstacles = projectileObstacles;
      this.maxUrgentThreats = maxUrgentThreats;
      this.threatTtcThreshold = threatTtcThreshold;
      this.closestApproachThreshold = closestApproachThreshold;
      this.holdTicks = holdTicks;
   }
}
