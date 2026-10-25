package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import java.util.Collection;
import java.util.Optional;
import net.minecraft.core.BlockPos;

public interface BuildingFootprintIndex {
   Optional<BuildingFootprint> findFootprint(BuildingId var1);

   Optional<BuildingFootprintCell> findCell(BlockPos var1);

   Collection<BuildingFootprint> findBuildingsInChunk(long var1);

   void recordFootprint(BuildingFootprint var1);

   void removeBuilding(BuildingId var1);

   void clear();
}
