package com.verr1.taov.experimental_island.persistence;

import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandState;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class MapBackedIslandRepository implements IslandRepository {
   private final Map<IslandId, IslandState> islands = new LinkedHashMap<>();

   @Override
   public Collection<IslandState> findAll() {
      return Collections.unmodifiableCollection(this.islands.values());
   }

   @Override
   public Optional<IslandState> find(IslandId islandId) {
      return Optional.ofNullable(this.islands.get(islandId));
   }

   @Override
   public void save(IslandState islandState) {
      this.islands.put(islandState.id(), islandState);
   }

   @Override
   public void delete(IslandId islandId) {
      this.islands.remove(islandId);
   }
}
