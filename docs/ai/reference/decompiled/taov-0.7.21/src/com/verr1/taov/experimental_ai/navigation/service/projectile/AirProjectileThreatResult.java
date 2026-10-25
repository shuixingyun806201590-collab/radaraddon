package com.verr1.taov.experimental_ai.navigation.service.projectile;

import java.util.List;
import org.joml.Vector3d;

public record AirProjectileThreatResult(
   boolean active,
   boolean held,
   double minTtc,
   double minClosestApproach,
   Vector3d dominantThreatPosition,
   Vector3d rawAvoidanceDirection,
   List<AirProjectileThreatSample> urgentThreats,
   boolean validAvoidance,
   String reason
) {
   public AirProjectileThreatResult(
      boolean active,
      boolean held,
      double minTtc,
      double minClosestApproach,
      Vector3d dominantThreatPosition,
      Vector3d rawAvoidanceDirection,
      List<AirProjectileThreatSample> urgentThreats,
      boolean validAvoidance,
      String reason
   ) {
      minTtc = Math.max(0.0, minTtc);
      minClosestApproach = Math.max(0.0, minClosestApproach);
      dominantThreatPosition = dominantThreatPosition == null ? new Vector3d() : new Vector3d(dominantThreatPosition);
      rawAvoidanceDirection = rawAvoidanceDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(rawAvoidanceDirection);
      urgentThreats = List.copyOf(urgentThreats == null ? List.of() : urgentThreats);
      reason = reason == null ? "unknown" : reason;
      this.active = active;
      this.held = held;
      this.minTtc = minTtc;
      this.minClosestApproach = minClosestApproach;
      this.dominantThreatPosition = dominantThreatPosition;
      this.rawAvoidanceDirection = rawAvoidanceDirection;
      this.urgentThreats = urgentThreats;
      this.validAvoidance = validAvoidance;
      this.reason = reason;
   }

   public static AirProjectileThreatResult empty(String reason) {
      return new AirProjectileThreatResult(
         false,
         false,
         Double.POSITIVE_INFINITY,
         Double.POSITIVE_INFINITY,
         new Vector3d(),
         new Vector3d(0.0, 0.0, 1.0),
         List.of(),
         false,
         reason == null ? "empty" : reason
      );
   }

   public boolean hasThreat() {
      return this.active || this.held;
   }

   public int urgentThreatCount() {
      return this.urgentThreats.size();
   }

   public AirProjectileThreatResult asHeld(String reason) {
      return new AirProjectileThreatResult(
         false,
         true,
         this.minTtc,
         this.minClosestApproach,
         this.dominantThreatPosition,
         this.rawAvoidanceDirection,
         this.urgentThreats,
         this.validAvoidance,
         reason == null ? "held" : reason
      );
   }
}
