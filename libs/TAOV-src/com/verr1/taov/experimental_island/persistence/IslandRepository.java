package com.verr1.taov.experimental_island.persistence;

import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandState;
import java.util.Collection;
import java.util.Optional;

public interface IslandRepository {
   Collection<IslandState> findAll();

   Optional<IslandState> find(IslandId var1);

   void save(IslandState var1);

   void delete(IslandId var1);
}
