package com.verr1.taov.experimental_island.domain;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class BuildingClaim {
   private final ClaimId id;
   private final IslandId islandId;
   private final JobId jobId;
   private final BuildingId buildingId;
   private final PlotSlotId slotId;
   private final String blueprintId;
   private final Direction rotation;
   private final BlockPos anchorPos;
   private final HorizontalBounds claimedBounds;
   private final HorizontalBounds clearanceBounds;
   private BuildingClaimStage stage;

   public BuildingClaim(
      ClaimId id,
      IslandId islandId,
      JobId jobId,
      BuildingId buildingId,
      PlotSlotId slotId,
      String blueprintId,
      Direction rotation,
      BlockPos anchorPos,
      HorizontalBounds claimedBounds,
      HorizontalBounds clearanceBounds,
      BuildingClaimStage stage
   ) {
      this.id = Objects.requireNonNull(id);
      this.islandId = Objects.requireNonNull(islandId);
      this.jobId = Objects.requireNonNull(jobId);
      this.buildingId = Objects.requireNonNull(buildingId);
      this.slotId = Objects.requireNonNull(slotId);
      this.blueprintId = blueprintId == null ? "" : blueprintId;
      this.rotation = rotation == null ? Direction.SOUTH : rotation;
      this.anchorPos = Objects.requireNonNull(anchorPos);
      this.claimedBounds = Objects.requireNonNull(claimedBounds);
      this.clearanceBounds = Objects.requireNonNull(clearanceBounds);
      this.stage = stage == null ? BuildingClaimStage.PROVISIONAL : stage;
   }

   public ClaimId id() {
      return this.id;
   }

   public IslandId islandId() {
      return this.islandId;
   }

   public JobId jobId() {
      return this.jobId;
   }

   public BuildingId buildingId() {
      return this.buildingId;
   }

   public PlotSlotId slotId() {
      return this.slotId;
   }

   public String blueprintId() {
      return this.blueprintId;
   }

   public Direction rotation() {
      return this.rotation;
   }

   public BlockPos anchorPos() {
      return this.anchorPos;
   }

   public HorizontalBounds claimedBounds() {
      return this.claimedBounds;
   }

   public HorizontalBounds clearanceBounds() {
      return this.clearanceBounds;
   }

   public BuildingClaimStage stage() {
      return this.stage;
   }

   public boolean isReleased() {
      return this.stage == BuildingClaimStage.RELEASED;
   }

   public void confirm() {
      this.stage = BuildingClaimStage.CONFIRMED;
   }

   public void release() {
      this.stage = BuildingClaimStage.RELEASED;
   }
}
