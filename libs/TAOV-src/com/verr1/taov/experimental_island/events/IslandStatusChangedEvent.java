package com.verr1.taov.experimental_island.events;

import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import java.util.Objects;

public record IslandStatusChangedEvent(IslandId islandId, long gameTime, IslandLifecycleStatus oldStatus, IslandLifecycleStatus newStatus)
   implements IslandEvent {
   public IslandStatusChangedEvent(IslandId islandId, long gameTime, IslandLifecycleStatus oldStatus, IslandLifecycleStatus newStatus) {
      islandId = Objects.requireNonNull(islandId);
      oldStatus = oldStatus == null ? IslandLifecycleStatus.NORMAL : oldStatus;
      newStatus = newStatus == null ? IslandLifecycleStatus.NORMAL : newStatus;
      this.islandId = islandId;
      this.gameTime = gameTime;
      this.oldStatus = oldStatus;
      this.newStatus = newStatus;
   }
}
