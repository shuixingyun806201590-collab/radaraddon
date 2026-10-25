package com.verr1.taov.experimental_island.events;

import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Objects;

public record IslandTierChangedEvent(IslandId islandId, long gameTime, int oldTier, int newTier) implements IslandEvent {
   public IslandTierChangedEvent(IslandId islandId, long gameTime, int oldTier, int newTier) {
      islandId = Objects.requireNonNull(islandId);
      oldTier = Math.max(1, oldTier);
      newTier = Math.max(oldTier, newTier);
      this.islandId = islandId;
      this.gameTime = gameTime;
      this.oldTier = oldTier;
      this.newTier = newTier;
   }
}
