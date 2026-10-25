package com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanTemporal;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import java.util.List;
import kotlin.Pair;

public class AsyncTFlipFlop extends BooleanTemporal<AsyncTFlipFlop.TFFState> {
   public AsyncTFlipFlop() {
      super(List.of("i", "clk"), List.of("o"), AsyncTFlipFlop.TFFState::new);
   }

   protected Pair<List<Boolean>, AsyncTFlipFlop.TFFState> transitBoolean(List<Boolean> input, AsyncTFlipFlop.TFFState state) {
      boolean i = input.get(0);
      boolean clk = input.get(1);
      boolean lastOutput = state.lastOutput;
      boolean lastClock = state.lastClock;
      if (clk && !lastClock) {
         lastOutput = !i;
      }

      state.lastOutput = lastOutput;
      state.lastClock = clk;
      return new Pair(List.of(lastOutput), state);
   }

   @Override
   public Factory<? extends NamedComponent> factory() {
      return CimulinkFactory.ASYNC_T_FF;
   }

   public static class TFFState {
      boolean lastOutput = false;
      boolean lastClock = false;
   }
}
