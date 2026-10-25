package com.verr1.taov.blocks.harbor_shop;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class HarborShopOfferList {
   public static final String HARBOR_COMMON = "taov_core:harbor_common";
   public static final String HARBOR_WEAPONS = "taov_core:harbor_weapons";
   public static final String HARBOR_SPECIAL = "taov_core:harbor_special";

   private HarborShopOfferList() {
   }

   public static List<HarborShopOffersV1> get(String categoryKey) {
      return HarborShopOfferLoader.INSTANCE.get(categoryKey);
   }

   public static Set<String> categories() {
      return HarborShopOfferLoader.INSTANCE.categories();
   }

   public static Map<String, List<HarborShopOffersV1>> view() {
      return HarborShopOfferLoader.INSTANCE.view();
   }
}
