package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;

public class SliderPlant extends Plant {
   private final DynamicSliderBlockEntity dsb;

   public SliderPlant(DynamicSliderBlockEntity plant) {
      super(
         new Plant.builder()
            .in("deploy", plant::setTarget)
            .in("lock", l -> plant.lockAsync(l > 0.5))
            .in("force", plant::setOutputForce)
            .out("current", () -> plant.getController().getValue())
            .out("distance", plant::getSlideDistance)
      );
      this.dsb = plant;
   }

   public DynamicSliderBlockEntity plant() {
      return this.dsb;
   }
}
