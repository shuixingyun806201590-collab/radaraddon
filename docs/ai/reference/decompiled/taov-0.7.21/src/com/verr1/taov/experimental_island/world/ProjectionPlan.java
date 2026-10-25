package com.verr1.taov.experimental_island.world;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class ProjectionPlan {
   private final String blueprintId;
   private final List<GroundPreparationPlacement> groundPreparations;
   private final List<ProjectionBlockPlacement> placements;
   private final Set<BlockPos> removals;
   private final BuildingFootprint footprint;

   public ProjectionPlan(
      String blueprintId,
      List<GroundPreparationPlacement> groundPreparations,
      List<ProjectionBlockPlacement> placements,
      Set<BlockPos> removals,
      BuildingFootprint footprint
   ) {
      this.blueprintId = blueprintId == null ? "" : blueprintId;
      this.groundPreparations = List.copyOf(groundPreparations == null ? List.of() : groundPreparations);
      this.placements = List.copyOf(placements == null ? List.of() : placements);
      this.removals = new LinkedHashSet<>(removals == null ? Set.of() : removals);
      this.footprint = Objects.requireNonNull(footprint);
   }

   public String blueprintId() {
      return this.blueprintId;
   }

   public List<GroundPreparationPlacement> groundPreparations() {
      return this.groundPreparations;
   }

   public List<ProjectionBlockPlacement> placements() {
      return this.placements;
   }

   public Set<BlockPos> removals() {
      return Collections.unmodifiableSet(this.removals);
   }

   public BuildingFootprint footprint() {
      return this.footprint;
   }

   public boolean isEmpty() {
      return this.groundPreparations.isEmpty() && this.placements.isEmpty() && this.removals.isEmpty();
   }
}
