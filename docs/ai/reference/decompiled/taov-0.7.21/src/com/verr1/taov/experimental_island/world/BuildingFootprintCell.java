package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Objects;

public record BuildingFootprintCell(IslandId islandId, BuildingId buildingId, String blueprintId, boolean anchorCell) {
   public BuildingFootprintCell(IslandId islandId, BuildingId buildingId, String blueprintId, boolean anchorCell) {
      islandId = Objects.requireNonNull(islandId);
      buildingId = Objects.requireNonNull(buildingId);
      blueprintId = blueprintId == null ? "" : blueprintId;
      this.islandId = islandId;
      this.buildingId = buildingId;
      this.blueprintId = blueprintId;
      this.anchorCell = anchorCell;
   }
}
