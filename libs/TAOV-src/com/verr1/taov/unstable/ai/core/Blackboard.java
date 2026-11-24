package com.verr1.taov.unstable.ai.core;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public class Blackboard {
   private final Map<Address<?>, Object> data = new HashMap<>();

   public <T> void set(Address<T> key, T value) {
      this.data.put(key, value);
   }

   public <T> T get(Address<T> key) {
      Object value = this.data.get(key);
      return key.clazz().isInstance(value) ? key.clazz().cast(value) : null;
   }

   public <T> T computeIfAbsent(Address<T> key, Supplier<T> factory) {
      Object value = this.data.get(key);
      if (value == null) {
         value = factory.get();
         this.data.put(key, value);
      }

      return key.clazz().cast(value);
   }

   public <T> void remove(Address<T> key) {
      this.data.remove(key);
   }

   public void clear() {
      this.data.clear();
   }
}
