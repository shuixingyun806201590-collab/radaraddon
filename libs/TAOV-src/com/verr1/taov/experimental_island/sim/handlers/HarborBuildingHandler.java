package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingUpgradeResult;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;
import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.gameplay.ShipTemplate;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class HarborBuildingHandler implements IslandBuildingHandler {
   @Override
   public String id() {
      return "harbor";
   }

   @Override
   public void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      if (building.level() > 0 && building.runtimeState() instanceof HarborRuntimeState harbor) {
         for (String shipId : harbor.shipTemplateIds()) {
            ShipTemplate ship = context.shipCatalog().find(shipId).orElse(null);
            if (ship != null) {
               frame.addTreasury((double)(-((int)((double)ship.cost() * 0.05))));
               if (frame.initialUsableTreasury() < 0) {
                  frame.addFriendliness((double)(-ship.cost()) * context.balance().friendlinessCoefficient() * 0.01);
               }
            }
         }

         BuildingUpgradeResult upgrade = IslandSimulationMath.advanceBuildingUpgrade(
            building,
            (double)frame.island().islandTier() / (double)(building.level() + 1) * context.balance().harborUpgradeRate(),
            context.balance().buildingMaxLevel()
         );
         this.emitBuildingUpgradeIfNeeded(frame, building, context, upgrade);
         if (upgrade.leveledUp()) {
            IslandSimulationMath.syncBuildingDerivedRuntime(building);
         }
      }
   }
}
