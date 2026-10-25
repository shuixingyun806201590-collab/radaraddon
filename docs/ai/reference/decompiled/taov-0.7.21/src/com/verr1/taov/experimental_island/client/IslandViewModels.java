package com.verr1.taov.experimental_island.client;

import com.verr1.taov.experimental_island.domain.IslandState;

public final class IslandViewModels {
   private IslandViewModels() {
   }

   public static IslandViewModel from(IslandState island) {
      return new IslandViewModel(
         island.id(),
         island.archetypeId(),
         island.status(),
         island.corePos(),
         island.islandTier(),
         island.development(),
         island.friendliness(),
         island.buildingCount(),
         (int)island.constructionJobCount(),
         (int)island.repairJobCount()
      );
   }
}
