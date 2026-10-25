package com.verr1.taov.experimental_ai.navigation.service.planner;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirNavigationObjective(String typeId, long generationTick, double goalX, double goalY, double goalZ, double goalYawRad, double preferredAltitude) {
   private static final AirNavigationObjective EMPTY = new AirNavigationObjective("empty", 0L, 0.0, 0.0, 0.0, 0.0, 0.0);

   public AirNavigationObjective(String typeId, long generationTick, double goalX, double goalY, double goalZ, double goalYawRad, double preferredAltitude) {
      typeId = typeId != null && !typeId.isBlank() ? typeId : "unnamed";
      this.typeId = typeId;
      this.generationTick = generationTick;
      this.goalX = goalX;
      this.goalY = goalY;
      this.goalZ = goalZ;
      this.goalYawRad = goalYawRad;
      this.preferredAltitude = preferredAltitude;
   }

   public static AirNavigationObjective empty() {
      return EMPTY;
   }

   public boolean isEmpty() {
      return this.generationTick <= 0L || "empty".equals(this.typeId);
   }

   public Vector3d goalPosition() {
      return new Vector3d(this.goalX, this.goalY, this.goalZ);
   }

   public double distanceSquaredTo(Vector3dc position) {
      if (position == null) {
         return Double.POSITIVE_INFINITY;
      } else {
         double dx = this.goalX - position.x();
         double dy = this.goalY - position.y();
         double dz = this.goalZ - position.z();
         return dx * dx + dy * dy + dz * dz;
      }
   }
}
