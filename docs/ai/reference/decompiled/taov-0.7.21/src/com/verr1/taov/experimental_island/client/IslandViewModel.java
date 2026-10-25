package com.verr1.taov.experimental_island.client;

import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import net.minecraft.core.BlockPos;

public record IslandViewModel(
   IslandId islandId,
   String archetypeId,
   IslandLifecycleStatus status,
   BlockPos corePos,
   int islandTier,
   double development,
   double friendliness,
   int buildingCount,
   int queuedConstructionJobs,
   int queuedRepairJobs
) {
}
