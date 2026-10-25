package com.verr1.taov.foundation.data.islands.buildings;

public enum ArsenalProductType {
   NOTHING("minecraft:air", 0.0, 21.0, 5),
   NORMAL_SAP("cbcmoreshells:normal_sap_shell", 1.0, 2.0, 1),
   NORMAL_APBCHE("cbcmoreshells:normal_apbc_shell", 1.0, 3.0, 2),
   LIGHT_APBCHE("cbcmoreshells:light_apbc_shell", 0.75, 3.0, 3),
   EXTENDED_AP("cbcmoreshells:extended_ap_shot", 1.0, 3.0, 2),
   APHE_SUPER_HEAVY("cbcmoreshells:aphe_super_heavy_shell", 0.5, 3.0, 3),
   REPAIR_SCRAP("taov_core:repair_scrap", 1.0, 3.0, 2),
   REPAIR_MECHANISM("taov_core:repair_mechanism", 0.5, 3.0, 2),
   NORMAL_SAP_SUPER_HEAVY("cbcmoreshells:normal_sap_super_heavy_shell", 0.75, 3.0, 3),
   EXTENDED_SAP("cbcmoreshells:extended_sap_shell", 1.0, 3.0, 2);

   private final String productItem;
   private final double quantityModifier;
   private final double weight;
   private final int requiredLevel;

   private ArsenalProductType(String productItem, double quantityModifier, double weight, int requiredLevel) {
      this.productItem = productItem;
      this.quantityModifier = quantityModifier;
      this.weight = weight;
      this.requiredLevel = requiredLevel;
   }

   public String getProductItem() {
      return this.productItem;
   }

   public static ArsenalProductType randomType() {
      ArsenalProductType[] values = values();
      double total = 0.0;

      for (ArsenalProductType type : values) {
         total += Math.max(0.0, type.weight);
      }

      if (total <= 0.0) {
         return values[(int)(Math.random() * (double)values.length)];
      } else {
         double r = Math.random() * total;
         double acc = 0.0;

         for (ArsenalProductType type : values) {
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

   public int requiredLevel() {
      return this.requiredLevel;
   }
}
