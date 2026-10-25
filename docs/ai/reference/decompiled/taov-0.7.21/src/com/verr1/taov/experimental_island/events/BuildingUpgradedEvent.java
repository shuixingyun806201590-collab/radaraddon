package com.verr1.taov.experimental_island.events;

import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Objects;

public record BuildingUpgradedEvent(IslandId islandId, long gameTime, BuildingId buildingId, String definitionId, int oldLevel, int newLevel)
   implements IslandEvent {
   public BuildingUpgradedEvent(IslandId islandId, long gameTime, BuildingId buildingId, String definitionId, int oldLevel, int newLevel) {
      islandId = Objects.requireNonNull(islandId);
      buildingId = Objects.requireNonNull(buildingId);
      if (definitionId != null && !definitionId.isBlank()) {
         oldLevel = Math.max(0, oldLevel);
         newLevel = Math.max(oldLevel, newLevel);
         this.islandId = islandId;
         this.gameTime = gameTime;
         this.buildingId = buildingId;
         this.definitionId = definitionId;
         this.oldLevel = oldLevel;
         this.newLevel = newLevel;
      } else {
         throw new IllegalArgumentException("definitionId must not be blank");
      }
   }
}
