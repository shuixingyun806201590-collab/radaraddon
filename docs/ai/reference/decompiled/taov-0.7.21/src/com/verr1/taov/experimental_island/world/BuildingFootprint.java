package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class BuildingFootprint {
   private final IslandId islandId;
   private final BuildingId buildingId;
   private final String blueprintId;
   private final BlockPos anchorPos;
   private final Set<BlockPos> occupiedCells;

   public BuildingFootprint(IslandId islandId, BuildingId buildingId, String blueprintId, BlockPos anchorPos, Set<BlockPos> occupiedCells) {
      this.islandId = Objects.requireNonNull(islandId);
      this.buildingId = Objects.requireNonNull(buildingId);
      this.blueprintId = blueprintId == null ? "" : blueprintId;
      this.anchorPos = Objects.requireNonNull(anchorPos);
      this.occupiedCells = new LinkedHashSet<>(occupiedCells == null ? Set.of() : occupiedCells);
   }

   public IslandId islandId() {
      return this.islandId;
   }

   public BuildingId buildingId() {
      return this.buildingId;
   }

   public String blueprintId() {
      return this.blueprintId;
   }

   public BlockPos anchorPos() {
      return this.anchorPos;
   }

   public Set<BlockPos> occupiedCells() {
      return Collections.unmodifiableSet(this.occupiedCells);
   }
}
