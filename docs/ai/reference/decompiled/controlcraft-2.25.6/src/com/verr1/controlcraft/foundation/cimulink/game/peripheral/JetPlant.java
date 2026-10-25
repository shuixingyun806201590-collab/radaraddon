package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;

public class JetPlant extends Plant {
   private final JetBlockEntity plant;

   public JetPlant(JetBlockEntity plant) {
      super(
         new Plant.builder()
            .in("thrust", t -> plant.thrust.write(t))
            .in("horizontal", t -> plant.horizontalAngle.write(t))
            .in("vertical", t -> plant.verticalAngle.write(t))
      );
      this.plant = plant;
   }

   private JetBlockEntity plant() {
      return this.plant;
   }
}
