package com.verr1.taov.foundation.ai.pathing.data;

public record Waypoint(double x, double z) implements GraphNode {
   @Override
   public double costWith(GraphNode other) {
      if (!(other instanceof Waypoint)) {
         throw new IllegalArgumentException("Incompatible GraphNode type");
      } else {
         double dx = this.x - ((Waypoint)other).x;
         double dz = this.z - ((Waypoint)other).z;
         return Math.sqrt(dx * dx + dz * dz);
      }
   }

   public Waypoint offset(double offsetX, double offsetZ) {
      return new Waypoint(this.x + offsetX, this.z + offsetZ);
   }
}
