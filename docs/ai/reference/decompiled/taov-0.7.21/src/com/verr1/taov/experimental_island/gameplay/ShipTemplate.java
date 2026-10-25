package com.verr1.taov.experimental_island.gameplay;

public record ShipTemplate(String id, String displayName, int strength, int cost, int weight, boolean multiUse) {
   public ShipTemplate(String id, String displayName, int strength, int cost, int weight, boolean multiUse) {
      if (id == null || id.isBlank()) {
         throw new IllegalArgumentException("id must not be blank");
      } else if (displayName != null && !displayName.isBlank()) {
         strength = Math.max(1, strength);
         cost = Math.max(1, cost);
         weight = Math.max(1, weight);
         this.id = id;
         this.displayName = displayName;
         this.strength = strength;
         this.cost = cost;
         this.weight = weight;
         this.multiUse = multiUse;
      } else {
         throw new IllegalArgumentException("displayName must not be blank");
      }
   }
}
