package com.verr1.taov.experimental_ai.navigation.intent.api;

import com.verr1.taov.experimental_ai.navigation.intent.registry.AirIntentLookup;

public interface AirIntentExtraContext extends AirIntentLookup {
   <T> AirIntentExtraContext put(Class<T> var1, T var2);

   void remove(Class<?> var1);

   void clear();

   default String debugSummary() {
      return this.getClass().getSimpleName();
   }
}
