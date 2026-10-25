package com.verr1.taov.foundation.threat_eval;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

public enum ThreatCategory {
   RACK("rack", 6.0),
   CANNON("cannon", 8.0),
   AUTOCANNON("autocannon", 5.0),
   RESOURCE("resource", 3.0),
   WEAKNESS("weakness", 1.5);

   private final String id;
   private final double defaultWeight;

   private ThreatCategory(String id, double defaultWeight) {
      this.id = id;
      this.defaultWeight = defaultWeight;
   }

   public String id() {
      return this.id;
   }

   public double defaultWeight() {
      return this.defaultWeight;
   }

   public boolean isOffensive() {
      return this == RACK || this == CANNON || this == AUTOCANNON;
   }

   @Nullable
   public static ThreatCategory fromId(@Nullable String id) {
      if (id != null && !id.isBlank()) {
         String normalized = id.trim().toLowerCase(Locale.ROOT);

         for (ThreatCategory category : values()) {
            if (category.id.equals(normalized)) {
               return category;
            }
         }

         return null;
      } else {
         return null;
      }
   }
}
