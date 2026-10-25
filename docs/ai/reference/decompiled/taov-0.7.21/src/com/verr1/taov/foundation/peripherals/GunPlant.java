package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.gun.single.GunBlockEntity;

public class GunPlant extends Plant {
   public GunPlant(GunBlockEntity gbe) {
      super(new builder().in("fire", v -> gbe.setActivated(v > 0.5)));
   }
}
