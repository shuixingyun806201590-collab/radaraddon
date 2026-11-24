package com.verr1.taov.blocks.experimental_island;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.runtime.IslandLevelRuntime;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public abstract class IslandBindingBlockEntity extends TaovIslandBuildingBase {
   private long experimentalIslandId = Long.MIN_VALUE;
   private String experimentalBuildingId = "";
   private final String definitionId;

   protected IslandBindingBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state, String definitionId) {
      super(typeIn, pos, state);
      this.definitionId = definitionId == null ? "" : definitionId;
      this.registerSaveLoad(this::experimentalIslandIdRaw, this::setExperimentalIslandIdRaw, SerializeUtils.LONG, TaovNetKeys.SYNC_0);
      this.registerSaveLoad(this::experimentalBuildingIdRaw, this::setExperimentalBuildingIdRaw, SerializeUtils.STRING, TaovNetKeys.SYNC_1);
   }

   @Override
   public void onLoad() {
      super.onLoad();
      if (!this.isClientSide() && this.hasExperimentalBinding()) {
         IslandLevelRuntime.get(this.level())
            .registerBinding(IslandId.of(this.experimentalIslandId), BuildingId.of(this.experimentalBuildingId), this.m_58899_(), this.getAnchorRotation());
      }
   }

   public void bindExperimental(IslandId islandId, BuildingId buildingId) {
      this.experimentalIslandId = islandId.value();
      this.experimentalBuildingId = buildingId.value();
      this.m_6596_();
      if (!this.isClientSide()) {
         IslandLevelRuntime.get(this.level()).registerBinding(islandId, buildingId, this.m_58899_(), this.getAnchorRotation());
      }
   }

   public void clearExperimentalBinding() {
      if (!this.isClientSide() && this.hasExperimentalBinding()) {
         IslandLevelRuntime.get(this.level()).unregisterBinding(BuildingId.of(this.experimentalBuildingId));
      }

      this.experimentalIslandId = Long.MIN_VALUE;
      this.experimentalBuildingId = "";
      this.m_6596_();
   }

   public boolean hasExperimentalBinding() {
      return !this.experimentalBuildingId.isBlank() && this.experimentalIslandId != Long.MIN_VALUE;
   }

   public String experimentalDefinitionId() {
      return this.definitionId;
   }

   public long experimentalIslandIdRaw() {
      return this.experimentalIslandId;
   }

   public void setExperimentalIslandIdRaw(long experimentalIslandId) {
      this.experimentalIslandId = experimentalIslandId;
   }

   public String experimentalBuildingIdRaw() {
      return this.experimentalBuildingId;
   }

   public void setExperimentalBuildingIdRaw(String experimentalBuildingId) {
      this.experimentalBuildingId = experimentalBuildingId == null ? "" : experimentalBuildingId;
   }

   protected Direction getAnchorRotation() {
      BlockState state = this.m_58900_();
      if (state.m_61138_(BlockStateProperties.f_61374_)) {
         return (Direction)state.m_61143_(BlockStateProperties.f_61374_);
      } else {
         return state.m_61138_(BlockStateProperties.f_61372_) ? (Direction)state.m_61143_(BlockStateProperties.f_61372_) : Direction.SOUTH;
      }
   }
}
