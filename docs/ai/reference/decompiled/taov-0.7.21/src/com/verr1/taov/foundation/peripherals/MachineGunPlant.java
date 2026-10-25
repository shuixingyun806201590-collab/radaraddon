package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.gun.machine.MachineGunBlockEntity;

public class MachineGunPlant extends Plant {
   public MachineGunPlant(MachineGunBlockEntity machineGun) {
      super(new builder().in("fire", value -> machineGun.setActivated(value > 0.5)));
   }
}
