package com.verr1.taov.experimental_island.domain;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class PlotSlot {
   private final PlotSlotId id;
   private final BlockPos anchorOffset;
   private final Direction rotation;
   private final Set<String> allowedTags;
   private final String unlockCondition;
   private final int searchRadius;
   private final int clearanceRadius;
   private BuildingId occupiedBy;

   public PlotSlot(PlotSlotId id, BlockPos anchorOffset, Direction rotation, Set<String> allowedTags, String unlockCondition) {
      this(id, anchorOffset, rotation, allowedTags, unlockCondition, 0, 0);
   }

   public PlotSlot(
      PlotSlotId id, BlockPos anchorOffset, Direction rotation, Set<String> allowedTags, String unlockCondition, int searchRadius, int clearanceRadius
   ) {
      this.id = Objects.requireNonNull(id);
      this.anchorOffset = Objects.requireNonNull(anchorOffset);
      this.rotation = rotation == null ? Direction.SOUTH : rotation;
      this.allowedTags = new LinkedHashSet<>(allowedTags == null ? Set.of() : allowedTags);
      this.unlockCondition = unlockCondition == null ? "" : unlockCondition;
      this.searchRadius = Math.max(0, searchRadius);
      this.clearanceRadius = Math.max(0, clearanceRadius);
   }

   public PlotSlotId id() {
      return this.id;
   }

   public BlockPos anchorOffset() {
      return this.anchorOffset;
   }

   public Direction rotation() {
      return this.rotation;
   }

   public Set<String> allowedTags() {
      return Collections.unmodifiableSet(this.allowedTags);
   }

   public String unlockCondition() {
      return this.unlockCondition;
   }

   public int searchRadius() {
      return this.searchRadius;
   }

   public int clearanceRadius() {
      return this.clearanceRadius;
   }

   public BuildingId occupiedBy() {
      return this.occupiedBy;
   }

   public boolean isOccupied() {
      return this.occupiedBy != null;
   }

   public void occupy(BuildingId buildingId) {
      this.occupiedBy = Objects.requireNonNull(buildingId);
   }

   public void release() {
      this.occupiedBy = null;
   }

   public boolean acceptsAny(Set<String> tags) {
      if (this.allowedTags.isEmpty()) {
         return true;
      } else if (tags != null && !tags.isEmpty()) {
         for (String tag : tags) {
            if (this.allowedTags.contains(tag)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }
}
