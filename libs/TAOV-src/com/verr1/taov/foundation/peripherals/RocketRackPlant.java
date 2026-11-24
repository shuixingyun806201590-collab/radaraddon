package com.verr1.taov.foundation.peripherals;

import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant.builder;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;

public class RocketRackPlant extends Plant {
   public RocketRackPlant(SingleTossRocketRackBlockEntity rrb) {
      super(new builder().in("fire", v -> accept(v, rrb)).out("cooldown", () -> (double)rrb.cooldown()));
   }

   private static void accept(double t, SingleTossRocketRackBlockEntity rrb) {
      if (t > 0.5) {
         rrb.scheduleToss();
      }
   }
}
