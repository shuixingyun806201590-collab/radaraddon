package com.verr1.taov.blocks.island_buildings.island_barrack;

import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class IslandBarrackBlockEntity extends TaovIslandBuildingBase {
   public IslandBarrackBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   @Override
   public BuildingType getBuildingType() {
      return BuildingType.BARRACK;
   }
}
