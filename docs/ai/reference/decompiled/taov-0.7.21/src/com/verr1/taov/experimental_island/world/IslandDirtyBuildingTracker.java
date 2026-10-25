package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Set;

public interface IslandDirtyBuildingTracker {
   void markDirty(IslandId var1, BuildingId var2);

   Set<BuildingId> drain(IslandId var1);
}
