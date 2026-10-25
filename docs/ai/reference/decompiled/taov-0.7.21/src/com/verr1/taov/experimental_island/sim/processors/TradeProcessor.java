package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.runtime.BuildingRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.TradeCenterRuntimeState;
import com.verr1.taov.experimental_island.domain.trade.TradeCommodityType;
import com.verr1.taov.experimental_island.domain.trade.TradeOffer;
import com.verr1.taov.experimental_island.gameplay.IslandIndustryKind;
import com.verr1.taov.experimental_island.gameplay.ShipTemplate;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;
import java.util.ArrayList;
import java.util.List;

public final class TradeProcessor implements IslandProcessor {
   private static final double SHIP_PRICE_COEFFICIENT = 25.5;

   @Override
   public String id() {
      return "trade";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      for (BuildingInstance building : frame.island().buildingValues()) {
         BuildingRuntimeState var6 = building.runtimeState();
         if (var6 instanceof TradeCenterRuntimeState) {
            TradeCenterRuntimeState tradeCenter = (TradeCenterRuntimeState)var6;
            if (building.level() > 0 && tradeCenter.lastRefreshTick() != context.gameTime()) {
               tradeCenter.replaceOffers(this.buildOffers(frame, context));
               tradeCenter.markRefreshed(context.gameTime());
            }
         }
      }
   }

   private List<TradeOffer> buildOffers(IslandSimulationFrame frame, IslandSimulationContext context) {
      List<TradeOffer> offers = new ArrayList<>();
      int islandTier = frame.island().islandTier();
      int usableTreasury = (int)(frame.island().treasury() - (double)context.balance().neutralTreasury(islandTier));
      if (frame.island().development() < 0.45 && frame.island().food() < 1.3 * (double)islandTier && usableTreasury > 0) {
         int quantity = (int)Math.min(
            Math.min((1.5 * (double)islandTier - frame.island().food()) / context.balance().foodPerStock(), 18.0), (double)usableTreasury / 40.0
         );
         int price = Math.min((int)(20.0 / (frame.island().development() + 0.1) * 0.95), 80);
         this.addOfferIfAvailable(offers, new TradeOffer(null, TradeCommodityType.FOOD, "food", Math.max(quantity, 0), price, false, true, 1, 1));
      }

      if (frame.island().development() > 0.6 && frame.island().food() > 0.7 * (double)islandTier) {
         int quantity = Math.min((int)((frame.island().food() - 0.7 * (double)islandTier) / context.balance().foodPerStock()), 25);
         int price = Math.min((int)(20.0 / (frame.island().development() + 0.1)), 80);
         this.addOfferIfAvailable(offers, new TradeOffer(null, TradeCommodityType.FOOD, "food", Math.max(quantity, 0), price, true, false, 1, 1));
      }

      for (IslandIndustryKind industry : IslandIndustryKind.values()) {
         double amount = frame.island().stockpile(industry.stockpileKey());
         if (amount > (double)(islandTier * 2 + 6)) {
            this.addOfferIfAvailable(
               offers,
               new TradeOffer(
                  null,
                  TradeCommodityType.INDUSTRIAL_RESOURCE,
                  industry.stockpileKey(),
                  Math.max((int)(amount - (double)(islandTier * 2 + 5)), 0),
                  40,
                  true,
                  false,
                  1,
                  1
               )
            );
         } else if (amount < (double)(islandTier * 2 + 6)) {
            this.addOfferIfAvailable(
               offers,
               new TradeOffer(
                  null,
                  TradeCommodityType.INDUSTRIAL_RESOURCE,
                  industry.stockpileKey(),
                  Math.max((int)((double)(islandTier * 2 + 5) - amount), 0),
                  70,
                  false,
                  true,
                  1,
                  1
               )
            );
         }
      }

      if (frame.island().friendliness() > 0.6) {
         this.addOfferIfAvailable(
            offers, new TradeOffer(null, TradeCommodityType.POLICY, "defence_protocol", Math.max(islandTier - 1, 0), 21, true, false, 1, 1)
         );

         for (BuildingInstance building : frame.island().buildingValues()) {
            BuildingRuntimeState var20 = building.runtimeState();
            if (var20 instanceof HarborRuntimeState) {
               HarborRuntimeState harbor = (HarborRuntimeState)var20;

               for (String shipId : harbor.shipTemplateIds()) {
                  ShipTemplate ship = context.shipCatalog().find(shipId).orElse(null);
                  if (ship != null && ship.multiUse()) {
                     int requiredLevel = Math.min(ship.strength() / 46 + 1, 5);
                     this.addOfferIfAvailable(
                        offers, new TradeOffer(null, TradeCommodityType.SHIP, ship.id(), 1, (int)((double)ship.cost() * 25.5), true, false, requiredLevel, 1)
                     );
                  }
               }
            }
         }
      }

      return List.copyOf(offers);
   }

   private void addOfferIfAvailable(List<TradeOffer> offers, TradeOffer offer) {
      if (offer.available()) {
         offers.add(offer);
      }
   }
}
