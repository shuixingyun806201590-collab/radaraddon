package com.verr1.taov.experimental_island.gameplay;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandState;
import java.util.concurrent.ThreadLocalRandom;

public enum IslandIndustryKind {
   LUXURY("luxury") {
      @Override
      public double produce(IslandState island, BuildingInstance building, IslandBalanceProfile balance) {
         return balance.factoryCoefficient()
            * island.productivity()
            * Math.sqrt((double)Math.max(1, building.level()))
            * (island.attractiveness() + 0.5 * island.foodResource());
      }
   },
   BUILDING_MATERIAL("building_material") {
      @Override
      public double produce(IslandState island, BuildingInstance building, IslandBalanceProfile balance) {
         return balance.factoryCoefficient() * island.productivity() * Math.sqrt((double)Math.max(1, building.level())) * (island.oreResource() + 0.25);
      }
   },
   MECHANICAL_PARTS("mechanical_parts") {
      @Override
      public double produce(IslandState island, BuildingInstance building, IslandBalanceProfile balance) {
         return balance.factoryCoefficient() * island.productivity() * Math.sqrt((double)Math.max(1, building.level())) * (island.oreResource() + 0.25);
      }
   },
   SHIP_STEEL("ship_steel") {
      @Override
      public double produce(IslandState island, BuildingInstance building, IslandBalanceProfile balance) {
         return balance.factoryCoefficient() * island.productivity() * Math.sqrt((double)Math.max(1, building.level())) * (island.oreResource() + 0.25);
      }
   };

   private final String stockpileKey;

   private IslandIndustryKind(String stockpileKey) {
      this.stockpileKey = stockpileKey;
   }

   public String stockpileKey() {
      return this.stockpileKey;
   }

   public abstract double produce(IslandState var1, BuildingInstance var2, IslandBalanceProfile var3);

   public static IslandIndustryKind randomType() {
      IslandIndustryKind[] values = values();
      return values[ThreadLocalRandom.current().nextInt(values.length)];
   }
}
