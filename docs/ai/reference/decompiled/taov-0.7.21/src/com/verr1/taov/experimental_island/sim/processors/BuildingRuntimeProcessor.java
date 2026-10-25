package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingLifecycleState;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class BuildingRuntimeProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "building_runtime";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      for (BuildingInstance building : frame.island().buildingValues()) {
         if (building.state() != BuildingLifecycleState.PLANNED
            && building.state() != BuildingLifecycleState.UNDER_CONSTRUCTION
            && building.state() != BuildingLifecycleState.UNDER_REPAIR
            && building.state() != BuildingLifecycleState.DESTROYED) {
            BuildingDefinition definition = context.definitions().findBuilding(building.definitionId()).orElse(null);
            if (definition != null) {
               context.handlers().get(definition.handlerId()).tick(frame, building, context);
            }
         }
      }
   }
}
