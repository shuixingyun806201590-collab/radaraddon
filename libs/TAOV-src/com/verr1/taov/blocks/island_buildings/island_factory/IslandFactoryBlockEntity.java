package com.verr1.taov.blocks.island_buildings.island_factory;

import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class IslandFactoryBlockEntity extends TaovIslandBuildingBase {
   public IslandFactoryBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   @Override
   public BuildingType getBuildingType() {
      return BuildingType.FACTORY;
   }
}
