package com.verr1.taov.experimental_island.gameplay;

import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.trade.TradeOffer;

public final class IslandTradeService {
   private final IslandBalanceProfile balance;

   public IslandTradeService(IslandBalanceProfile balance) {
      this.balance = balance;
   }

   public IslandTradeResult apply(IslandState island, TradeOffer offer, int count) {
      return IslandTradeCommands.apply(island, offer, count, this.balance);
   }
}
