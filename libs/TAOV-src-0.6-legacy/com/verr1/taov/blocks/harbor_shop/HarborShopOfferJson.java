package com.verr1.taov.blocks.harbor_shop;

public class HarborShopOfferJson {
   public HarborShopOfferJson.StackJson input;
   public HarborShopOfferJson.StackJson output;
   public int stock;
   public int emeraldPrice;
   public boolean isCharging = true;
   public int requiredLevel = 0;
   public int weight = 1;

   public static class StackJson {
      public String id;
      public int count = 1;
      public String nbt;
   }
}
