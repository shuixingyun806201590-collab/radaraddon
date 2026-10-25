package com.verr1.taov.experimental_ai.navigation.intent.api;

import java.util.Optional;

public interface AirIntentState {
   default <T> Optional<T> cast(Class<T> type) {
      return type.isInstance(this) ? Optional.of(type.cast(this)) : Optional.empty();
   }

   default <T> T require(Class<T> type) {
      return this.cast(type).orElseThrow(() -> new IllegalStateException("Unexpected intent state type: " + type.getName()));
   }

   default String debugSummary() {
      return this.getClass().getSimpleName();
   }
}
