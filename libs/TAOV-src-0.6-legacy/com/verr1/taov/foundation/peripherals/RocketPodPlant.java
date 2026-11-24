package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodBlockEntity;

public class RocketPodPlant extends Plant {
   public RocketPodPlant(RocketPodBlockEntity be) {
      super(new builder().in("fire", v -> be.setActivated(v > 0.5)));
   }
}
