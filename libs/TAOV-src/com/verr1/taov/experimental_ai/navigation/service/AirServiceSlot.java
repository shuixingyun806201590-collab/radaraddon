package com.verr1.taov.experimental_ai.navigation.service;

public record AirServiceSlot(String id) {
   public AirServiceSlot(String id) {
      if (id != null && !id.isBlank()) {
         this.id = id;
      } else {
         throw new IllegalArgumentException("id must not be blank");
      }
   }

   public static AirServiceSlot of(String id) {
      return new AirServiceSlot(id);
   }
}
