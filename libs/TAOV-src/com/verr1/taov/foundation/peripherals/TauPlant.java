package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MutablePlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MutablePlant.builder;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;
import com.verr1.taov.blocks.rocket_rack.tau.TauRackBlockEntity;

public class TauPlant extends MutablePlant {
   private boolean latched = false;

   public TauPlant(TauRackBlockEntity rrb) {
      super(
         new builder()
            .in("fire", (p, v) -> accept(v, rrb, (TauPlant)p))
            .out("cooldown", $ -> (double)rrb.cooldown())
            .out("track", $ -> rrb.hasAliveProjectile() ? 1.0 : 0.0)
      );
   }

   private static void accept(double t, SingleTossRocketRackBlockEntity rrb, TauPlant self) {
      if (t > 0.5 && !self.latched) {
         rrb.scheduleToss();
      }

      self.latched = t > 0.5;
   }
}
