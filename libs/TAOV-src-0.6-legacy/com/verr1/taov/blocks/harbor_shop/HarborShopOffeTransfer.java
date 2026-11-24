package com.verr1.taov.blocks.harbor_shop;

import java.util.List;

public class HarborShopOffeTransfer {
   public final List<HarborShopOffersV1> offers;
   public final List<Integer> index;

   public HarborShopOffeTransfer(List<HarborShopOffersV1> offers, List<Integer> index) {
      this.offers = offers;
      this.index = index;
   }
}
