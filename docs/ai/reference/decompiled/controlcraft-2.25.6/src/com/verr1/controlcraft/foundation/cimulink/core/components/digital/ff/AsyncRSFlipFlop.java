package com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanTemporal;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import java.util.List;
import kotlin.Pair;

public class AsyncRSFlipFlop extends BooleanTemporal<Boolean> {
   public AsyncRSFlipFlop() {
      super(List.of("R", "S", "clk"), List.of("Q"), () -> false);
   }

   protected Pair<List<Boolean>, Boolean> transitBoolean(List<Boolean> input, Boolean lastClock) {
      boolean R = input.get(0);
      boolean S = input.get(1);
      boolean clk = input.get(2);
      boolean out = false;
      if (R && !S) {
         out = false;
      } else if (!R && S) {
         out = true;
      } else if (R && S) {
         out = lastClock;
      } else {
         out = lastClock;
      }

      return new Pair(List.of(out), clk);
   }

   @Override
   public Factory<? extends NamedComponent> factory() {
      return CimulinkFactory.ASYNC_RS_FF;
   }
}
