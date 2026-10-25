package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class MapBackedIslandAnchorLocator implements IslandAnchorLocator {
   private final Map<BuildingId, IslandAnchorBinding> bindings = new LinkedHashMap<>();

   @Override
   public Optional<IslandAnchorBinding> find(BuildingId buildingId) {
      return Optional.ofNullable(this.bindings.get(buildingId));
   }

   public void register(IslandAnchorBinding binding) {
      this.bindings.put(binding.buildingId(), binding);
   }

   public void unregister(BuildingId buildingId) {
      this.bindings.remove(buildingId);
   }

   public void clear() {
      this.bindings.clear();
   }
}
