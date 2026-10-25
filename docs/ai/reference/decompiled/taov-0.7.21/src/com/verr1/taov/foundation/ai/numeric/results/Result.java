package com.verr1.taov.foundation.ai.numeric.results;

public interface Result<T> {
   T value();

   String status();

   default boolean valid() {
      return this.status().equals("valid");
   }
}
