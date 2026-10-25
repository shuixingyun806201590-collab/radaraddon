package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;

public class AIFlightPlant extends Plant {
   public AIFlightPlant(AIFlightBlockEntity abe) {
      super(
         new builder()
            .in("m_pitch", abe::setManualPitch)
            .in("m_yaw", abe::setManualYaw)
            .in("m_roll", abe::setManualRoll)
            .in("manual", v -> abe.setManual(v > 0.5))
            .in("vel", abe::setSpeed)
            .in("abs_view_x", abe::setViewX)
            .in("abs_view_y", abe::setViewY)
            .in("abs_view_z", abe::setViewZ)
      );
   }
}
