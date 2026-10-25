package com.verr1.taov.foundation.data.islands.buildings;

public enum MinerResourceType {
   IRON("minecraft:raw_iron", 1.2, 8.0),
   GOLD("minecraft:raw_gold", 0.2, 1.0),
   COAL("minecraft:coal", 1.5, 8.0),
   NETHERRACK("minecraft:netherrack", 1.5, 2.0),
   ANDESITE("minecraft:andesite", 1.5, 3.0),
   COPPER("minecraft:raw_copper", 1.2, 3.0),
   QUARTZ("minecraft:quartz", 0.5, 1.0),
   ZINC("create:raw_zinc", 0.8, 2.0),
   GUNPOWDER("minecraft:gunpowder", 0.75, 6.0),
   HAMBURGER("farmersdelight:hamburger", 0.4, 1.0),
   SLATE_STEEL("cbcmoreshells:raw_slate_steel", 1.0, 7.0),
   REDSTONE("minecraft:redstone", 1.2, 4.0);

   private final String mine;
   private final double quantityModifier;
   private final double weight;

   private MinerResourceType(String mine, double quantityModifier, double weight) {
      this.mine = mine;
      this.quantityModifier = quantityModifier;
      this.weight = weight;
   }

   public String getMine() {
      return this.mine;
   }

   public static MinerResourceType randomType() {
      MinerResourceType[] values = values();
      double total = 0.0;

      for (MinerResourceType type : values) {
         total += Math.max(0.0, type.weight);
      }

      if (total <= 0.0) {
         return values[(int)(Math.random() * (double)values.length)];
      } else {
         double r = Math.random() * total;
         double acc = 0.0;

         for (MinerResourceType type : values) {
            acc += Math.max(0.0, type.weight);
            if (r < acc) {
               return type;
            }
         }

         return values[values.length - 1];
      }
   }

   public double quantityModifier() {
      return this.quantityModifier;
   }
}
