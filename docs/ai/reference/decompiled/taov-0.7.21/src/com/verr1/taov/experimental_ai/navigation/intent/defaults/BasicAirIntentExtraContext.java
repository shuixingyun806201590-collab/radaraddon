package com.verr1.taov.experimental_ai.navigation.intent.defaults;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentExtraContext;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class BasicAirIntentExtraContext implements AirIntentExtraContext {
   private final Map<Class<?>, Object> values = new ConcurrentHashMap<>();

   public <T> BasicAirIntentExtraContext put(Class<T> type, T value) {
      if (type != null && value != null) {
         this.values.put(type, value);
      }

      return this;
   }

   @Override
   public void remove(Class<?> type) {
      if (type != null) {
         this.values.remove(type);
      }
   }

   @Override
   public void clear() {
      this.values.clear();
   }

   @Override
   public <T> Optional<T> get(Class<T> type) {
      if (type == null) {
         return Optional.empty();
      } else {
         Object value = this.values.get(type);
         return !type.isInstance(value) ? Optional.empty() : Optional.of(type.cast(value));
      }
   }
}
