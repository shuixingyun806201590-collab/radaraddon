package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import java.util.Optional;

public interface IslandAnchorLocator {
   Optional<IslandAnchorBinding> find(BuildingId var1);
}
