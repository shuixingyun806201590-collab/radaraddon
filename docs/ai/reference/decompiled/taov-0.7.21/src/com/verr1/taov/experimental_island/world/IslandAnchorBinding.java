package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public record IslandAnchorBinding(BuildingId buildingId, BlockPos anchorPos, Direction rotation) {
   public IslandAnchorBinding(BuildingId buildingId, BlockPos anchorPos, Direction rotation) {
      buildingId = Objects.requireNonNull(buildingId);
      anchorPos = Objects.requireNonNull(anchorPos);
      rotation = rotation == null ? Direction.SOUTH : rotation;
      this.buildingId = buildingId;
      this.anchorPos = anchorPos;
      this.rotation = rotation;
   }
}
