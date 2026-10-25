package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.items.TradeStockItem;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.concurrent.ThreadLocalRandom;

public enum IndustryType {
   LUXURY {
      @Override
      public void produceOrConsume(TaovIslandStatsData islandStats, double amount) {
         islandStats.cargo.luxury += amount;
      }

      @Override
      public double getAmountInCargo(TaovIslandStatsData islandStats) {
         return islandStats.cargo.luxury;
      }

      @Override
      public void manufacture(TaovIslandStatsData islandStats, BuildingData building) {
         double productivity = islandStats.properties.productivity;
         double producedAmount = TaovIslandUtils.FACTORY_COEF
            * (0.75 * productivity * Math.sqrt((double)building.level) + 0.5)
            * (islandStats.attributes.attractiveness + 0.5 * islandStats.attributes.foodResource);
         islandStats.cargo.luxury += producedAmount;
      }

      @Override
      public TradeStockItem getAssociatedTradeStock() {
         return (TradeStockItem)TaovItems.LUXURY_TRADE_STOCK.get();
      }
   },
   BUILDING_MATERIAL {
      @Override
      public void produceOrConsume(TaovIslandStatsData islandStats, double amount) {
         islandStats.cargo.buildingMaterial += amount;
      }

      @Override
      public double getAmountInCargo(TaovIslandStatsData islandStats) {
         return islandStats.cargo.buildingMaterial;
      }

      @Override
      public void manufacture(TaovIslandStatsData islandStats, BuildingData building) {
         double productivity = islandStats.properties.productivity;
         double producedAmount = TaovIslandUtils.FACTORY_COEF
            * (0.8 * productivity * Math.sqrt((double)building.level) + 0.52)
            * (islandStats.attributes.oreResource + 0.25);
         islandStats.cargo.buildingMaterial += producedAmount;
      }

      @Override
      public TradeStockItem getAssociatedTradeStock() {
         return (TradeStockItem)TaovItems.BUILDING_MATERIAL_TRADE_STOCK.get();
      }
   },
   MECHANICAL_PARTS {
      @Override
      public void produceOrConsume(TaovIslandStatsData islandStats, double amount) {
         islandStats.cargo.mechanical_parts += amount;
      }

      @Override
      public double getAmountInCargo(TaovIslandStatsData islandStats) {
         return islandStats.cargo.mechanical_parts;
      }

      @Override
      public void manufacture(TaovIslandStatsData islandStats, BuildingData building) {
         double productivity = islandStats.properties.productivity;
         double producedAmount = TaovIslandUtils.FACTORY_COEF
            * (0.8 * productivity * Math.sqrt((double)building.level) + 0.52)
            * (islandStats.attributes.oreResource + 0.25);
         islandStats.cargo.mechanical_parts += producedAmount;
      }

      @Override
      public TradeStockItem getAssociatedTradeStock() {
         return (TradeStockItem)TaovItems.MECHANICAL_PARTS_TRADE_STOCK.get();
      }
   },
   SHIP_STEEL {
      @Override
      public void produceOrConsume(TaovIslandStatsData islandStats, double amount) {
         islandStats.cargo.ship_steel += amount;
      }

      @Override
      public double getAmountInCargo(TaovIslandStatsData islandStats) {
         return islandStats.cargo.ship_steel;
      }

      @Override
      public void manufacture(TaovIslandStatsData islandStats, BuildingData building) {
         double productivity = islandStats.properties.productivity;
         double producedAmount = TaovIslandUtils.FACTORY_COEF
            * (0.8 * productivity * Math.sqrt((double)building.level) + 0.52)
            * (islandStats.attributes.oreResource + 0.25);
         islandStats.cargo.ship_steel += producedAmount;
      }

      @Override
      public TradeStockItem getAssociatedTradeStock() {
         return (TradeStockItem)TaovItems.SHIP_STEEL_TRADE_STOCK.get();
      }
   };

   public static IndustryType randomType() {
      IndustryType[] values = values();
      return values[ThreadLocalRandom.current().nextInt(values.length)];
   }

   public abstract void produceOrConsume(TaovIslandStatsData var1, double var2);

   public double getAmountInCargo(TaovIslandStatsData islandStats) {
      return 0.0;
   }

   public abstract void manufacture(TaovIslandStatsData var1, BuildingData var2);

   public abstract TradeStockItem getAssociatedTradeStock();
}
