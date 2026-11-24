package com.verr1.taov.blocks;

import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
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
}
