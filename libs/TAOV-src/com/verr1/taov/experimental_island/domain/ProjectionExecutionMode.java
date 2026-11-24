package com.verr1.taov.experimental_island.domain;

public enum ProjectionExecutionMode {
   STAGED,
   IMMEDIATE;

   public boolean isImmediate() {
      return this == IMMEDIATE;
   }
}
