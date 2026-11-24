package com.verr1.taov.experimental_island.gameplay;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.runtime.BuildingRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;
import com.verr1.taov.experimental_island.domain.trade.TradeOffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class IslandTradeCommands {
   private IslandTradeCommands() {
   }

   public static IslandTradeResult apply(IslandState island, TradeOffer offer, int requestedCount, IslandBalanceProfile balance) {
      int safeCount = Math.max(0, Math.min(requestedCount, Math.min(offer.quantity(), offer.maxPerTrade())));
      if (safeCount == 0 || !offer.available()) {
         return IslandTradeResult.noOp();
      } else if (!canApply(island, offer, safeCount, balance)) {
         return IslandTradeResult.noOp();
      } else {
         int treasuryDelta = offer.unitPrice() * safeCount;
         if (!offer.islandSells()) {
            treasuryDelta *= -1;
         }

         double friendlinessDelta = 0.00125;
         double foodDelta = 0.0;
         Map<String, Double> stockpileDeltas = new LinkedHashMap<>();
         List<String> grantedShipTemplateIds = new ArrayList<>();
         Map<String, Integer> grantedPolicies = new LinkedHashMap<>();
         island.setTreasury(island.treasury() + (double)treasuryDelta);
         island.setFriendliness(island.friendliness() + friendlinessDelta);
         switch (offer.commodityType()) {
            case FOOD:
               foodDelta = (double)safeCount * balance.foodPerStock();
               if (offer.islandSells()) {
                  foodDelta *= -1.0;
               }

               island.setFood(island.food() + foodDelta);
               break;
            case INDUSTRIAL_RESOURCE:
               double delta = offer.islandSells() ? (double)(-safeCount) : (double)safeCount;
               island.addStockpile(offer.commodityId(), delta);
               stockpileDeltas.put(offer.commodityId(), delta);
               break;
            case SHIP:
               if (offer.islandSells()) {
                  removeShips(island, offer.commodityId(), safeCount);

                  for (int i = 0; i < safeCount; i++) {
                     grantedShipTemplateIds.add(offer.commodityId());
                  }
               } else {
                  addShips(island, offer.commodityId(), safeCount);
               }
               break;
            case POLICY:
               grantedPolicies.put(offer.commodityId(), safeCount);
         }

         return new IslandTradeResult(
            true,
            safeCount,
            treasuryDelta,
            friendlinessDelta,
            foodDelta,
            Map.copyOf(stockpileDeltas),
            List.copyOf(grantedShipTemplateIds),
            Map.copyOf(grantedPolicies)
         );
      }
   }

   private static boolean canApply(IslandState island, TradeOffer offer, int count, IslandBalanceProfile balance) {
      return switch (offer.commodityType()) {
         case FOOD -> offer.islandSells() ? island.food() >= (double)count * balance.foodPerStock() : true;
         case INDUSTRIAL_RESOURCE -> offer.islandSells() ? island.stockpile(offer.commodityId()) >= (double)count : true;
         case SHIP -> offer.islandSells() ? countShips(island, offer.commodityId()) >= count : freeHarborCapacity(island) >= count;
         case POLICY -> true;
      };
   }

   private static int countShips(IslandState island, String shipTemplateId) {
      int total = 0;

      for (BuildingInstance building : island.buildingValues()) {
         BuildingRuntimeState var6 = building.runtimeState();
         if (var6 instanceof HarborRuntimeState) {
            HarborRuntimeState harbor = (HarborRuntimeState)var6;

            for (String entry : harbor.shipTemplateIds()) {
               if (entry.equals(shipTemplateId)) {
                  total++;
               }
            }
         }
      }

      return total;
   }

   private static int freeHarborCapacity(IslandState island) {
      int total = 0;

      for (BuildingInstance building : island.buildingValues()) {
         if (building.runtimeState() instanceof HarborRuntimeState harbor) {
            total += Math.max(0, harbor.capacity() - harbor.shipTemplateIds().size());
         }
      }

      return total;
   }

   private static void removeShips(IslandState island, String shipTemplateId, int count) {
      int remaining = count;

      for (BuildingInstance building : island.buildingValues()) {
         BuildingRuntimeState var7 = building.runtimeState();
         if (var7 instanceof HarborRuntimeState) {
            HarborRuntimeState harbor = (HarborRuntimeState)var7;

            while (remaining > 0 && harbor.removeShip(shipTemplateId)) {
               remaining--;
            }

            if (remaining <= 0) {
               return;
            }
         }
      }
   }

   private static void addShips(IslandState island, String shipTemplateId, int count) {
      int remaining = count;

      for (BuildingInstance building : island.buildingValues()) {
         BuildingRuntimeState var7 = building.runtimeState();
         if (var7 instanceof HarborRuntimeState) {
            HarborRuntimeState harbor = (HarborRuntimeState)var7;

            while (remaining > 0 && harbor.addShip(shipTemplateId)) {
               remaining--;
            }

            if (remaining <= 0) {
               return;
            }
         }
      }
   }
}
