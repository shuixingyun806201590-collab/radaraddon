package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class DiplomacyProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "diplomacy";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
   }
}
