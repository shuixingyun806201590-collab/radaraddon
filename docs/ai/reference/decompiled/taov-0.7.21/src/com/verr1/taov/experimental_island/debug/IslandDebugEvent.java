package com.verr1.taov.experimental_island.debug;

import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.JobId;
import org.jetbrains.annotations.Nullable;

public record IslandDebugEvent(
   long gameTime,
   int level,
   IslandDebugChannel channel,
   @Nullable IslandId islandId,
   @Nullable BuildingId buildingId,
   @Nullable JobId jobId,
   String source,
   String message
) {
   public IslandDebugEvent(
      long gameTime,
      int level,
      IslandDebugChannel channel,
      @Nullable IslandId islandId,
      @Nullable BuildingId buildingId,
      @Nullable JobId jobId,
      String source,
      String message
   ) {
      channel = channel == null ? IslandDebugChannel.RUNTIME : channel;
      source = source == null ? "" : source;
      message = message == null ? "" : message;
      level = IslandDebugLevels.clamp(level);
      this.gameTime = gameTime;
      this.level = level;
      this.channel = channel;
      this.islandId = islandId;
      this.buildingId = buildingId;
      this.jobId = jobId;
      this.source = source;
      this.message = message;
   }
}
