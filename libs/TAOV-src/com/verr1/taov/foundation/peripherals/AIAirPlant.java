package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.ai_air.AIAirBlockEntity;

public class AIAirPlant extends Plant {
   public AIAirPlant(AIAirBlockEntity aab) {
      super(
         new builder()
            .in("abs_view_x", aab.action::overrideDirectionX)
            .in("abs_view_y", aab.action::overrideDirectionY)
            .in("abs_view_z", aab.action::overrideDirectionZ)
      );
   }
}
