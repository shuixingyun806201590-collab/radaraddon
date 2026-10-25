package com.verr1.taov.blocks.harbor_shop;

public class HarborShopOfferGroupJson {
   public String name;
   public double stockWave;
   public double priceWave;
   public int numberOfOffers;

   public static HarborShopOffersGroup toOfferGroup(HarborShopOfferGroupJson j) {
      return new HarborShopOffersGroup(j.name, j.stockWave, j.priceWave, j.numberOfOffers);
   }
}
