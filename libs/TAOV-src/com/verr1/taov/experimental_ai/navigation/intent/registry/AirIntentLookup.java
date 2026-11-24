package com.verr1.taov.experimental_ai.navigation.intent.registry;

import java.util.Optional;

public interface AirIntentLookup {
   default <T> Optional<T> get(Class<T> type) {
      return Optional.empty();
   }

   default <T> T require(Class<T> type) {
      return this.get(type).orElseThrow(() -> new IllegalStateException("Missing intent capability: " + type.getName()));
   }

   default boolean has(Class<?> type) {
      return this.get(type).isPresent();
   }
}
