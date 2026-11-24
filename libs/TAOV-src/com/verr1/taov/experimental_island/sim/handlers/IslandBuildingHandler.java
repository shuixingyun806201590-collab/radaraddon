package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingUpgradeResult;
import com.verr1.taov.experimental_island.events.BuildingUpgradedEvent;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public interface IslandBuildingHandler {
   String id();

   default void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
   }

   default int repairPriority(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      return 0;
   }

   default boolean canUpgrade(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      return true;
   }

   default void emitBuildingUpgradeIfNeeded(
      IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context, BuildingUpgradeResult result
   ) {
      if (result != null && result.leveledUp()) {
         frame.emit(
            new BuildingUpgradedEvent(frame.island().id(), context.gameTime(), building.id(), building.definitionId(), result.oldLevel(), result.newLevel())
         );
      }
   }
}
