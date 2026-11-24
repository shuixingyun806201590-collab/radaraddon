package com.verr1.taov.blocks.island_buildings.island_shipdock;

import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class IslandShipdockBlockEntity extends TaovIslandBuildingBase {
   public IslandShipdockBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   @Override
   public BuildingType getBuildingType() {
      return BuildingType.SHIPYARD;
   }
}
