package com.verr1.taov.experimental_island.gameplay;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingUpgradeResult;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.runtime.AirportRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;

public final class IslandSimulationMath {
   private IslandSimulationMath() {
   }

   public static boolean roll(double chance) {
      return Math.random() < chance;
   }

   public static BuildingUpgradeResult advanceBuildingUpgrade(BuildingInstance building, double progress, int maximumLevel) {
      return building.advanceUpgrade(progress, maximumLevel);
   }

   public static BuildingUpgradeResult boostBuildingWithBuildingMaterial(
      BuildingInstance building, IslandState island, int buildingCount, IslandBalanceProfile balance
   ) {
      if (building.level() > 0 && buildingCount > 0) {
         double current = island.stockpile("building_material");
         if (current <= 0.5) {
            return BuildingUpgradeResult.unchanged(building.level());
         } else {
            double boostAmount = Math.max(0.25, current * 0.05) / (double)buildingCount;
            island.addStockpile("building_material", -boostAmount * balance.factoryCoefficient());
            return advanceBuildingUpgrade(building, boostAmount * 0.1 / (double)building.level(), balance.buildingMaxLevel());
         }
      } else {
         return BuildingUpgradeResult.unchanged(building.level());
      }
   }

   public static void clampEconomy(IslandState island, IslandBalanceProfile balance) {
      island.setDevelopment(Math.max(0.03, Math.min(1.0, island.development())));
      island.setFood(Math.min(island.food(), balance.maximumFood(island.islandTier())));
      island.setFriendliness(Math.max(0.0, Math.min(1.0, island.friendliness())));
      int cap = balance.standardCargoCap(island.islandTier());
      island.setStockpile("building_material", Math.min(island.stockpile("building_material"), (double)cap));
      island.setStockpile("luxury", Math.min(island.stockpile("luxury"), (double)cap));
      island.setStockpile("mechanical_parts", Math.min(island.stockpile("mechanical_parts"), (double)cap));
      island.setStockpile("ship_steel", Math.min(island.stockpile("ship_steel"), (double)cap));
   }

   public static void syncBuildingDerivedRuntime(BuildingInstance building) {
      if (building.runtimeState() instanceof HarborRuntimeState harbor) {
         harbor.setCapacity(Math.max(harbor.capacity(), building.level()));
      } else if (building.runtimeState() instanceof AirportRuntimeState airport) {
         airport.syncCapacityFromLevel(building.level());
      }
   }
}
