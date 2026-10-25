package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.runtime.FactoryRuntimeState;
import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class FactoryBuildingHandler implements IslandBuildingHandler {
   @Override
   public String id() {
      return "factory";
   }

   @Override
   public void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      if (building.level() > 0 && building.runtimeState() instanceof FactoryRuntimeState factory) {
         double var7 = factory.industryKind().produce(frame.island(), building, context.balance());
         frame.island().addStockpile(factory.industryKind().stockpileKey(), var7);
         this.emitBuildingUpgradeIfNeeded(
            frame,
            building,
            context,
            IslandSimulationMath.boostBuildingWithBuildingMaterial(building, frame.island(), frame.buildingCount(), context.balance())
         );
      }
   }
}
