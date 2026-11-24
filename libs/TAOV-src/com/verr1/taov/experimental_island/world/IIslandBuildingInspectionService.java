package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingInstance;

public interface IIslandBuildingInspectionService {
   BuildingInspectionResult inspect(BuildingInstance var1, BuildingDefinition var2);
}
