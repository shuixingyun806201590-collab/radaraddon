package com.verr1.taov.experimental_island.domain;

import java.util.UUID;

public record JobId(String value) {
   public JobId(String value) {
      if (value != null && !value.isBlank()) {
         this.value = value;
      } else {
         throw new IllegalArgumentException("value must not be blank");
      }
   }

   public static JobId of(String value) {
      return new JobId(value);
   }

   public static JobId random() {
      return new JobId(UUID.randomUUID().toString());
   }
}
