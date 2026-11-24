package com.verr1.taov.blocks;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class TaovIslandBuildingBase extends TaovIslandBase {
   public TaovIslandBuildingBase(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public BuildingType getBuildingType() {
      return BuildingType.COMMON;
   }

   public void registerBuilding() {
      if (!this.noBuilding()) {
         Optional<TaovIslandStatsData> islandOpt = TaovIslandUtils.getIslandAt(this.level(), this.m_58899_());
         if (!islandOpt.isEmpty()) {
            TaovIslandStatsData island = islandOpt.get();
            long posLong = this.m_58899_().m_121878_();
            if (!island.buildings.containsKey(posLong)) {
               island.buildings.put(posLong, this.getBuildingType().initialize(this.m_58899_()));
               TaovIslandStatsStorage.get(this.level()).m_77762_();
            }
         }
      }
   }

   public void removeBuilding() {
      if (!this.noBuilding()) {
         Optional<TaovIslandStatsData> islandOpt = TaovIslandUtils.getIslandAt(this.level(), this.m_58899_());
         if (!islandOpt.isEmpty()) {
            TaovIslandStatsData island = islandOpt.get();
            long posLong = this.m_58899_().m_121878_();
            island.buildings.remove(posLong);
            TaovIslandStatsStorage.get(this.level()).m_77762_();
         }
      }
   }

   public boolean noBuilding() {
      return false;
   }

   public void onLoad() {
      super.onLoad();
      if (!this.isClientSide()) {
         ControlCraftServer.SERVER_EXECUTOR.executeLater(this::registerBuilding, 10);
      }
   }
}
