package com.verr1.taov.foundation.ai.pathing.data;

import java.util.Objects;

public class GridNode implements GraphNode {
   public int gx;
   public int gz;

   public GridNode(int gx, int gz) {
      this.gx = gx;
      this.gz = gz;
   }

   @Override
   public boolean equals(Object o) {
      if (this == o) {
         return true;
      } else if (o != null && this.getClass() == o.getClass()) {
         GridNode node = (GridNode)o;
         return this.gx == node.gx && this.gz == node.gz;
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.gx, this.gz);
   }

   @Override
   public double costWith(GraphNode other) {
      if (!(other instanceof GridNode)) {
         throw new IllegalArgumentException("Incompatible GraphNode type");
      } else {
         double dx = (double)(this.gx - ((GridNode)other).gx);
         double dz = (double)(this.gz - ((GridNode)other).gz);
         return Math.sqrt(dx * dx + dz * dz);
      }
   }
}
