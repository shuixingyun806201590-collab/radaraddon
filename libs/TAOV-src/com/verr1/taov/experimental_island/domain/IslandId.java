package com.verr1.taov.experimental_island.domain;

public record IslandId(long value) {
   public static IslandId of(long value) {
      return new IslandId(value);
   }
}
