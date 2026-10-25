package com.verr1.taov.experimental_island.domain;

public record PlotSlotId(String value) {
   public PlotSlotId(String value) {
      if (value != null && !value.isBlank()) {
         this.value = value;
      } else {
         throw new IllegalArgumentException("value must not be blank");
      }
   }

   public static PlotSlotId of(String value) {
      return new PlotSlotId(value);
   }
}
