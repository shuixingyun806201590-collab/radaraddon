package com.verr1.taov.blocks.ai_spawner;

public class AIVehicleUnitConverter {
   public static AIVehicleUnit toVehicleUnit(AIVehicleUnitJson j) {
      return new AIVehicleUnit(j.namespace, j.name, j.vehicleType, j.strengthReference, j.profession, j.weight, j.generateDistance);
   }
}
