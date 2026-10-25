package com.verr1.taov.foundation.island.shipdock;

public class IslandShipdockUnitConverter {
   public static IslandShipdockUnit toVehicleUnit(IslandShipdockUnitJson j) {
      return new IslandShipdockUnit(j.namespace, j.name, j.vehicleType, j.strengthReference, j.profession, j.weight, j.generateDistance, j.cost, j.multiuse);
   }
}
