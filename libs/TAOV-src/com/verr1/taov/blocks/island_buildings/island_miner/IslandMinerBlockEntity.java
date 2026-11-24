package com.verr1.taov.blocks.island_buildings.island_miner;

import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class IslandMinerBlockEntity extends TaovIslandBuildingBase {
   public IslandMinerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   @Override
   public BuildingType getBuildingType() {
      return BuildingType.MINER;
   }
}
