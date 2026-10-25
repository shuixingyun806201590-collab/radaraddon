package com.verr1.taov.experimental_island.notifications;

import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Objects;

public record IslandNotification(IslandId islandId, long gameTime, String title, String message) {
   public IslandNotification(IslandId islandId, long gameTime, String title, String message) {
      islandId = Objects.requireNonNull(islandId);
      title = title == null ? "" : title;
      message = message == null ? "" : message;
      this.islandId = islandId;
      this.gameTime = gameTime;
      this.title = title;
      this.message = message;
   }
}
