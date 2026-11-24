package com.verr1.taov.experimental_island.domain.trade;

import java.util.Objects;
import java.util.UUID;

public record TradeOffer(
   String offerId,
   TradeCommodityType commodityType,
   String commodityId,
   int quantity,
   int unitPrice,
   boolean islandSells,
   boolean customsCheck,
   int requiredPlayerLevel,
   int maxPerTrade
) {
   public TradeOffer(
      String offerId,
      TradeCommodityType commodityType,
      String commodityId,
      int quantity,
      int unitPrice,
      boolean islandSells,
      boolean customsCheck,
      int requiredPlayerLevel,
      int maxPerTrade
   ) {
      if (offerId == null || offerId.isBlank()) {
         offerId = UUID.randomUUID().toString();
      }

      commodityType = Objects.requireNonNull(commodityType);
      if (commodityId != null && !commodityId.isBlank()) {
         quantity = Math.max(0, quantity);
         unitPrice = Math.max(0, unitPrice);
         requiredPlayerLevel = Math.max(0, requiredPlayerLevel);
         maxPerTrade = Math.max(1, maxPerTrade);
         this.offerId = offerId;
         this.commodityType = commodityType;
         this.commodityId = commodityId;
         this.quantity = quantity;
         this.unitPrice = unitPrice;
         this.islandSells = islandSells;
         this.customsCheck = customsCheck;
         this.requiredPlayerLevel = requiredPlayerLevel;
         this.maxPerTrade = maxPerTrade;
      } else {
         throw new IllegalArgumentException("commodityId must not be blank");
      }
   }

   public boolean available() {
      return this.quantity > 0;
   }
}
