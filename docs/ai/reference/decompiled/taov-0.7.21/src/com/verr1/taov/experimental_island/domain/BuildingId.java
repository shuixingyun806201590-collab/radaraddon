package com.verr1.taov.experimental_island.domain;

import java.util.UUID;

public record BuildingId(String value) {
   public BuildingId(String value) {
      if (value != null && !value.isBlank()) {
         this.value = value;
      } else {
         throw new IllegalArgumentException("value must not be blank");
      }
   }

   public static BuildingId of(String value) {
      return new BuildingId(value);
   }

   public static BuildingId random() {
      return new BuildingId(UUID.randomUUID().toString());
   }
}
