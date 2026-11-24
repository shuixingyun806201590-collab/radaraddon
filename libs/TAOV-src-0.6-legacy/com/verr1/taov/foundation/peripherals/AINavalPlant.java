package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.ai_naval.AINavalBlockEntity;

public class AINavalPlant extends Plant {
   public AINavalPlant(AINavalBlockEntity abe) {
      super(new builder().in("dir_x", v -> abe.view_x = v).in("dir_z", v -> abe.view_z = v).in("th", v -> abe.th = v));
   }
}
