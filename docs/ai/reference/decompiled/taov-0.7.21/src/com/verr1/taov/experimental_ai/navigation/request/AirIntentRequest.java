package com.verr1.taov.experimental_ai.navigation.request;

public interface AirIntentRequest {
   default String typeId() {
      return this.getClass().getSimpleName();
   }

   default String debugSummary() {
      return this.typeId();
   }
}
