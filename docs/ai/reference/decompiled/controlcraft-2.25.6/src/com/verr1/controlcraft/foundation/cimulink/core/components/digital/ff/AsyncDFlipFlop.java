package com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanTemporal;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import java.util.List;
import kotlin.Pair;

public class AsyncDFlipFlop extends BooleanTemporal<AsyncDFlipFlop.DFFState> {
   public AsyncDFlipFlop() {
      super(List.of("i", "clk"), List.of("o"), AsyncDFlipFlop.DFFState::new);
   }

   protected Pair<List<Boolean>, AsyncDFlipFlop.DFFState> transitBoolean(List<Boolean> input, AsyncDFlipFlop.DFFState state) {
      boolean i = input.get(0);
      boolean clk = input.get(1);
      boolean lastOutput = state.lastOutput;
      boolean lastClock = state.lastClock;
      if (clk && !lastClock) {
         lastOutput = i;
      }

      state.lastOutput = lastOutput;
      state.lastClock = clk;
      return new Pair(List.of(lastOutput), state);
   }

   @Override
   public Factory<? extends NamedComponent> factory() {
      return CimulinkFactory.ASYNC_D_FF;
   }

   public static class DFFState {
      boolean lastOutput = false;
      boolean lastClock = false;
   }
}
