package com.verr1.taov.experimental_island.domain;

import java.util.UUID;

public record ClaimId(String value) {
   public ClaimId(String value) {
      if (value != null && !value.isBlank()) {
         this.value = value;
      } else {
         throw new IllegalArgumentException("value must not be blank");
      }
   }

   public static ClaimId of(String value) {
      return new ClaimId(value);
   }

   public static ClaimId random() {
      return new ClaimId(UUID.randomUUID().toString());
   }
}
