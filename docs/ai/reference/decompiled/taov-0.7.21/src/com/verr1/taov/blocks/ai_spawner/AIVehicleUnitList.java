package com.verr1.taov.blocks.ai_spawner;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class AIVehicleUnitList {
   public static final String COMMON_SHIP = "taov_core:common_ship";
   public static final String COMMON_AIRCRAFT = "taov_core:common_aircraft";
   public static final String CARRIER_BASED_AIRCRAFT = "taov_core:carrier_based_aircraft";
   public static final String RIVER_SHIP = "taov_core:river_ship";
   public static final String RAIDS = "taov_core:raids";

   private AIVehicleUnitList() {
   }

   public static List<AIVehicleUnit> get(String categoryKey) {
      return AIVehicleUnitLoader.INSTANCE.get(categoryKey);
   }

   public static Set<String> categories() {
      return AIVehicleUnitLoader.INSTANCE.categories();
   }

   public static Map<String, List<AIVehicleUnit>> view() {
      return AIVehicleUnitLoader.INSTANCE.view();
   }
}
