package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingUpgradeResult;
import com.verr1.taov.experimental_island.domain.runtime.AirportRuntimeState;
import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class AirportBuildingHandler implements IslandBuildingHandler {
   @Override
   public String id() {
      return "airport";
   }

   @Override
   public void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      if (building.level() > 0 && building.runtimeState() instanceof AirportRuntimeState airport) {
         airport.syncCapacityFromLevel(building.level());
         double var11 = frame.workingProductivity() * (double)building.level() / 12.0;
         double parts = frame.island().stockpile("mechanical_parts");
         if (parts > 1.0) {
            double consumed = Math.max(0.25, parts * 0.05) * context.balance().factoryCoefficient();
            frame.island().addStockpile("mechanical_parts", -consumed);
            var11 += consumed / 2.0;
         }

         airport.addFighters(var11);
         airport.addAttackers(var11);
         airport.addBombers(var11 / 2.0);
         if (frame.island().islandTier() > 2) {
            BuildingUpgradeResult upgrade = IslandSimulationMath.advanceBuildingUpgrade(
               building,
               (double)frame.island().islandTier() / (double)(building.level() + 1) * context.balance().airportUpgradeRate(),
               context.balance().buildingMaxLevel()
            );
            this.emitBuildingUpgradeIfNeeded(frame, building, context, upgrade);
            if (upgrade.leveledUp()) {
               airport.syncCapacityFromLevel(building.level());
            }

            this.emitBuildingUpgradeIfNeeded(
               frame,
               building,
               context,
               IslandSimulationMath.boostBuildingWithBuildingMaterial(building, frame.island(), frame.buildingCount(), context.balance())
            );
         }
      }
   }
}
