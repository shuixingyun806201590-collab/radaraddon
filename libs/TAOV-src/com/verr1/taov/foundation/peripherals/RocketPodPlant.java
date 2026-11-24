package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MutablePlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MutablePlant.builder;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodBlockEntity;

public class RocketPodPlant extends MutablePlant {
   private boolean lastTrigger = false;
   private final RocketPodBlockEntity be;

   public RocketPodPlant(RocketPodBlockEntity be) {
      super(
         new builder()
            .in("burst", (self, v) -> be.setActivated(v > 0.5))
            .in("fire", (self, v) -> ((RocketPodPlant)self).trigger(v > 0.5))
            .out("remains", $ -> (double)be.cachedRemains())
      );
      this.be = be;
   }

   private void trigger(boolean v) {
      if (!this.lastTrigger && v) {
         this.be.setExtraFireTrigger(true);
      }

      this.lastTrigger = v;
   }
}
