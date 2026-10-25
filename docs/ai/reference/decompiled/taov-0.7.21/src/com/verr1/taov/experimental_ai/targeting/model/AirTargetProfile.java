package com.verr1.taov.experimental_ai.targeting.model;

public record AirTargetProfile(boolean air, boolean sea, boolean ground, boolean slow, boolean big) {
   private static final AirTargetProfile EMPTY = new AirTargetProfile(false, false, false, false, false);

   public static AirTargetProfile empty() {
      return EMPTY;
   }
}
