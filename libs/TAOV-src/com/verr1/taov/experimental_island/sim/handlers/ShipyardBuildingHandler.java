package com.verr1.taov.experimental_island.sim.handlers;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.ShipyardRuntimeState;
import com.verr1.taov.experimental_island.gameplay.IslandSimulationMath;
import com.verr1.taov.experimental_island.gameplay.ShipTemplate;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class ShipyardBuildingHandler implements IslandBuildingHandler {
   @Override
   public String id() {
      return "shipyard";
   }

   @Override
   public void tick(IslandSimulationFrame frame, BuildingInstance building, IslandSimulationContext context) {
      if (building.level() > 0 && building.runtimeState() instanceof ShipyardRuntimeState shipyard) {
         HarborRuntimeState var13 = this.findHarborWithSpace(frame);
         if (shipyard.isIdle()) {
            double chance = 0.2 + frame.workingProductivity() / 5.0;
            if (frame.island().status() == IslandLifecycleStatus.CONFLICT) {
               chance += 0.1;
            }

            if (IslandSimulationMath.roll(chance) && var13 != null) {
               int maxStrength = 30 * frame.island().islandTier() + 50;
               int minStrength = (int)((double)maxStrength * 0.6);
               context.shipCatalog()
                  .pickForConstruction(frame.island().archetypeId(), minStrength, maxStrength)
                  .ifPresent(ship -> shipyard.queueShip(ship.id(), false));
            } else {
               if (var13 == null && frame.island().islandTier() > 2) {
                  IslandSimulationMath.boostBuildingWithBuildingMaterial(building, frame.island(), frame.buildingCount(), context.balance());
               }
            }
         } else {
            ShipTemplate current = context.shipCatalog().find(shipyard.queuedShipTemplateId()).orElse(null);
            if (current == null) {
               shipyard.clearQueue();
            } else {
               double contribution = 2.0 * frame.workingProductivity() * (double)building.level() / (double)current.cost();
               double shipSteel = frame.island().stockpile("ship_steel");
               if (shipSteel > 1.0) {
                  double consumed = Math.max(0.25, shipSteel * 0.05) * context.balance().factoryCoefficient();
                  frame.island().addStockpile("ship_steel", -consumed);
                  contribution += consumed * 15.0 / (double)current.cost();
               }

               shipyard.setCompletion(shipyard.completion() + contribution);
               if (shipyard.completion() > 1.0 && !shipyard.playerOrder() && var13 != null) {
                  var13.addShip(current.id());
                  shipyard.clearQueue();
               }

               if (frame.island().islandTier() > 1) {
                  this.emitBuildingUpgradeIfNeeded(
                     frame,
                     building,
                     context,
                     IslandSimulationMath.advanceBuildingUpgrade(
                        building, contribution * (double)current.cost() * 0.01 / (double)Math.max(1, building.level()), context.balance().buildingMaxLevel()
                     )
                  );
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

   private HarborRuntimeState findHarborWithSpace(IslandSimulationFrame frame) {
      for (BuildingInstance candidate : frame.island().buildingValues()) {
         if (candidate.runtimeState() instanceof HarborRuntimeState harbor && candidate.level() > 0 && harbor.hasRoom()) {
            return harbor;
         }
      }

      return null;
   }
}
