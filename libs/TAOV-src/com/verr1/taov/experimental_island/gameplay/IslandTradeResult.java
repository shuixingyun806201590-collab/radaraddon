package com.verr1.taov.experimental_island.gameplay;

import java.util.List;
import java.util.Map;

public record IslandTradeResult(
   boolean applied,
   int executedCount,
   int treasuryDelta,
   double friendlinessDelta,
   double foodDelta,
   Map<String, Double> stockpileDeltas,
   List<String> grantedShipTemplateIds,
   Map<String, Integer> grantedPolicies
) {
   private static final IslandTradeResult NO_OP = new IslandTradeResult(false, 0, 0, 0.0, 0.0, Map.of(), List.of(), Map.of());

   public static IslandTradeResult noOp() {
      return NO_OP;
   }
}
