package com.verr1.taov.experimental.decide.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public class AirTreeConfig {
   private final Map<String, Object> values = new LinkedHashMap<>();

   public AirTreeConfig set(String key, Object value) {
      this.values.put(key, value);
      return this;
   }

   public Optional<Object> get(String key) {
      return Optional.ofNullable(this.values.get(key));
   }

   public boolean isEmpty() {
      return this.values.isEmpty();
   }

   public Map<String, Object> values() {
      return Collections.unmodifiableMap(this.values);
   }

   public AirTreeConfig copy() {
      AirTreeConfig copy = new AirTreeConfig();
      copy.values.putAll(this.values);
      return copy;
   }
}
