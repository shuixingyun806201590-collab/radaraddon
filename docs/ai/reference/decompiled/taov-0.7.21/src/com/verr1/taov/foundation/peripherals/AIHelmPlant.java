package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.ai_helm.AIHelmBlockEntity;

public class AIHelmPlant extends Plant {
   public AIHelmPlant(AIHelmBlockEntity helm) {
      super(new builder().in("drive", helm::setThrust).in("pivot", helm::setPivot));
   }
}
