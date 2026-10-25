package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import java.util.Set;

public final class NoOpIslandBuildingInspectionService implements IIslandBuildingInspectionService {
   public static final NoOpIslandBuildingInspectionService INSTANCE = new NoOpIslandBuildingInspectionService();

   private NoOpIslandBuildingInspectionService() {
   }

   @Override
   public BuildingInspectionResult inspect(BuildingInstance building, BuildingDefinition definition) {
      return new BuildingInspectionResult(true, 1.0, Set.of());
   }
}
