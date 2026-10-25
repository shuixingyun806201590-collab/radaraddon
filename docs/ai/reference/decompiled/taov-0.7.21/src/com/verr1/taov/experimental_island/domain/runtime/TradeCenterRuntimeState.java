package com.verr1.taov.experimental_island.domain.runtime;

import com.verr1.taov.experimental_island.domain.trade.TradeOffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TradeCenterRuntimeState implements BuildingRuntimeState {
   private long lastRefreshTick = Long.MIN_VALUE;
   private final List<TradeOffer> offers = new ArrayList<>();

   @Override
   public String typeId() {
      return "trade_center";
   }

   public long lastRefreshTick() {
      return this.lastRefreshTick;
   }

   public void markRefreshed(long lastRefreshTick) {
      this.lastRefreshTick = lastRefreshTick;
   }

   public List<TradeOffer> offers() {
      return Collections.unmodifiableList(this.offers);
   }

   public void replaceOffers(List<TradeOffer> nextOffers) {
      this.offers.clear();
      this.offers.addAll(nextOffers);
   }
}
