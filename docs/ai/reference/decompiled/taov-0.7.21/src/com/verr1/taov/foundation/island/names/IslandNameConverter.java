package com.verr1.taov.foundation.island.names;

public class IslandNameConverter {
   public static IslandName toVehicleUnit(IslandNameJson j) {
      return new IslandName(j.name);
   }
}
