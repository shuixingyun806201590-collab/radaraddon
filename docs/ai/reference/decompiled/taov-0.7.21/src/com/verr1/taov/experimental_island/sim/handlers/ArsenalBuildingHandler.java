package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingUpgradeResult;
import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class ArsenalBuildingHandler implements IslandBuildingHandler {
   @Override
   public String id() {
      return "arsenal";
   }

   @Override
   public void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      if (building.level() > 0 && frame.initialUsableTreasury() >= 0) {
         frame.addTreasury((double)(-building.level()) * 12.0);
         frame.addNextProductivity((double)building.level() * context.balance().arsenalBoost());
         BuildingUpgradeResult upgrade = IslandSimulationMath.advanceBuildingUpgrade(
            building,
            (double)frame.island().islandTier() / (double)(building.level() + 1) * context.balance().arsenalUpgradeRate(),
            context.balance().buildingMaxLevel()
         );
         this.emitBuildingUpgradeIfNeeded(frame, building, context, upgrade);
         this.emitBuildingUpgradeIfNeeded(
            frame,
            building,
            context,
            IslandSimulationMath.boostBuildingWithBuildingMaterial(building, frame.island(), frame.buildingCount(), context.balance())
         );
      }
   }
}
