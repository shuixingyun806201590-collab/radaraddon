package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.propeller.PropellerControllerBlockEntity;

public class PropellerPlant extends Plant {
   private final PropellerControllerBlockEntity plant;

   public PropellerPlant(PropellerControllerBlockEntity plant) {
      super(new Plant.builder().in("target", plant::setTargetSpeed));
      this.plant = plant;
   }

   private PropellerControllerBlockEntity plant() {
      return this.plant;
   }
}
