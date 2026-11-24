package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class BarrackBuildingHandler implements IslandBuildingHandler {
   @Override
   public String id() {
      return "barrack";
   }

   @Override
   public void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      if (building.level() > 0) {
         frame.addDeclareWarChance((double)building.level() / 120.0);
      }
   }
}
