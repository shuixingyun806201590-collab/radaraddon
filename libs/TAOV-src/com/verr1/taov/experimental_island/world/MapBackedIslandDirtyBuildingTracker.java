package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class MapBackedIslandDirtyBuildingTracker implements IslandDirtyBuildingTracker {
   private final Map<IslandId, Set<BuildingId>> pending = new LinkedHashMap<>();

   @Override
   public void markDirty(IslandId islandId, BuildingId buildingId) {
      this.pending.computeIfAbsent(islandId, ignored -> new LinkedHashSet<>()).add(buildingId);
   }

   @Override
   public Set<BuildingId> drain(IslandId islandId) {
      Set<BuildingId> buildingIds = this.pending.remove(islandId);
      return buildingIds == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(buildingIds));
   }
}
