package com.verr1.taov.experimental_ai.navigation.intent.defaults;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentServices;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class BasicAirIntentServices implements AirIntentServices {
   private final Map<Class<?>, Object> capabilities = new ConcurrentHashMap<>();

   public <T> BasicAirIntentServices put(Class<T> type, T capability) {
      if (type != null && capability != null) {
         this.capabilities.put(type, capability);
      }

      return this;
   }

   public void remove(Class<?> type) {
      if (type != null) {
         this.capabilities.remove(type);
      }
   }

   @Override
   public <T> Optional<T> get(Class<T> type) {
      if (type == null) {
         return Optional.empty();
      } else {
         Object capability = this.capabilities.get(type);
         return capability != null && type.isInstance(capability) ? Optional.of(type.cast(capability)) : Optional.empty();
      }
   }
}
