package com.verr1.taov.experimental_island.domain;

import com.verr1.taov.experimental_island.domain.runtime.BuildingRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.EmptyRuntimeState;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class BuildingInstance {
   private final BuildingId id;
   private final String definitionId;
   private final BlockPos anchorPos;
   private final Direction rotation;
   private int level;
   private double upgradeProgress;
   private BuildingLifecycleState state;
   private double integrity;
   private double constructionProgress;
   private BuildingRuntimeState runtimeState;
   private final Set<PlotSlotId> occupiedSlots;
   private String blueprintStageId;

   public BuildingInstance(
      BuildingId id,
      String definitionId,
      BlockPos anchorPos,
      Direction rotation,
      int level,
      double upgradeProgress,
      BuildingLifecycleState state,
      double integrity,
      double constructionProgress,
      BuildingRuntimeState runtimeState,
      Set<PlotSlotId> occupiedSlots,
      String blueprintStageId
   ) {
      this.id = Objects.requireNonNull(id);
      if (definitionId != null && !definitionId.isBlank()) {
         this.definitionId = definitionId;
         this.anchorPos = Objects.requireNonNull(anchorPos);
         this.rotation = rotation == null ? Direction.SOUTH : rotation;
         this.level = Math.max(0, level);
         this.upgradeProgress = Math.max(0.0, upgradeProgress);
         this.state = state == null ? BuildingLifecycleState.PLANNED : state;
         this.integrity = Math.max(0.0, Math.min(1.0, integrity));
         this.constructionProgress = Math.max(0.0, constructionProgress);
         this.runtimeState = (BuildingRuntimeState)(runtimeState == null ? EmptyRuntimeState.INSTANCE : runtimeState);
         this.occupiedSlots = new LinkedHashSet<>(occupiedSlots == null ? Set.of() : occupiedSlots);
         this.blueprintStageId = blueprintStageId == null ? "" : blueprintStageId;
      } else {
         throw new IllegalArgumentException("definitionId must not be blank");
      }
   }

   public BuildingId id() {
      return this.id;
   }

   public String definitionId() {
      return this.definitionId;
   }

   public BlockPos anchorPos() {
      return this.anchorPos;
   }

   public Direction rotation() {
      return this.rotation;
   }

   public int level() {
      return this.level;
   }

   public void setLevel(int level) {
      this.level = Math.max(0, level);
   }

   public double upgradeProgress() {
      return this.upgradeProgress;
   }

   public void setUpgradeProgress(double upgradeProgress) {
      this.upgradeProgress = Math.max(0.0, upgradeProgress);
   }

   public BuildingLifecycleState state() {
      return this.state;
   }

   public void setState(BuildingLifecycleState state) {
      this.state = state == null ? BuildingLifecycleState.PLANNED : state;
   }

   public double integrity() {
      return this.integrity;
   }

   public double constructionProgress() {
      return this.constructionProgress;
   }

   public BuildingRuntimeState runtimeState() {
      return this.runtimeState;
   }

   public void setRuntimeState(BuildingRuntimeState runtimeState) {
      this.runtimeState = (BuildingRuntimeState)(runtimeState == null ? EmptyRuntimeState.INSTANCE : runtimeState);
   }

   public Set<PlotSlotId> occupiedSlots() {
      return Collections.unmodifiableSet(this.occupiedSlots);
   }

   public String blueprintStageId() {
      return this.blueprintStageId;
   }

   public void setBlueprintStageId(String blueprintStageId) {
      this.blueprintStageId = blueprintStageId == null ? "" : blueprintStageId;
   }

   public void addOccupiedSlot(PlotSlotId slotId) {
      this.occupiedSlots.add(Objects.requireNonNull(slotId));
   }

   public void clearOccupiedSlots() {
      this.occupiedSlots.clear();
   }

   public void beginConstruction() {
      this.constructionProgress = 0.0;
      this.state = BuildingLifecycleState.UNDER_CONSTRUCTION;
   }

   public void beginUpgrade() {
      this.state = BuildingLifecycleState.UPGRADING;
   }

   public void advanceConstruction(double amount) {
      this.constructionProgress = Math.max(0.0, this.constructionProgress + amount);
      if (this.constructionProgress >= 1.0) {
         this.constructionProgress = 1.0;
         this.state = BuildingLifecycleState.ACTIVE;
      }
   }

   public void markDamaged(double severity) {
      this.integrity = Math.max(0.0, this.integrity - Math.max(0.0, severity));
      if (this.integrity <= 0.0) {
         this.state = BuildingLifecycleState.DESTROYED;
      } else {
         if (this.state != BuildingLifecycleState.UNDER_CONSTRUCTION) {
            this.state = BuildingLifecycleState.DAMAGED;
         }
      }
   }

   public void setInspectedIntegrity(double integrity) {
      this.integrity = Math.max(0.0, Math.min(1.0, integrity));
      if (this.integrity <= 0.0) {
         this.state = BuildingLifecycleState.DESTROYED;
      } else if (this.integrity >= 1.0) {
         this.integrity = 1.0;
         if (this.state != BuildingLifecycleState.UNDER_CONSTRUCTION) {
            this.state = BuildingLifecycleState.ACTIVE;
         }
      } else if (this.state != BuildingLifecycleState.UNDER_CONSTRUCTION && this.state != BuildingLifecycleState.UNDER_REPAIR) {
         this.state = BuildingLifecycleState.DAMAGED;
      }
   }

   public void beginRepair() {
      this.state = BuildingLifecycleState.UNDER_REPAIR;
   }

   public void repair(double amount) {
      this.integrity = Math.min(1.0, this.integrity + Math.max(0.0, amount));
      if (this.integrity >= 1.0) {
         this.integrity = 1.0;
         this.state = BuildingLifecycleState.ACTIVE;
      }
   }

   public void destroy() {
      this.integrity = 0.0;
      this.state = BuildingLifecycleState.DESTROYED;
   }

   public BuildingUpgradeResult advanceUpgrade(double amount, int maximumLevel) {
      int oldLevel = this.level;
      if (this.level >= maximumLevel) {
         this.upgradeProgress = 0.0;
         return BuildingUpgradeResult.unchanged(oldLevel);
      } else {
         this.upgradeProgress = this.upgradeProgress + Math.max(0.0, amount);
         if (this.upgradeProgress > 1.0) {
            this.level++;
            this.upgradeProgress = 0.0;
         }

         return new BuildingUpgradeResult(oldLevel, this.level);
      }
   }
}
