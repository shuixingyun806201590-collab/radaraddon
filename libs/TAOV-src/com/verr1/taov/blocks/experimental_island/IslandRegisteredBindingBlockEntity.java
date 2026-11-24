package com.verr1.taov.blocks.experimental_island;

import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class IslandRegisteredBindingBlockEntity extends IslandBindingBlockEntity {
   public IslandRegisteredBindingBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state, "");
   }

   @Override
   public String experimentalDefinitionId() {
      return this.m_58900_().m_60734_() instanceof IslandBindingBlock block ? block.definitionId() : super.experimentalDefinitionId();
   }

   @Override
   public BuildingType getBuildingType() {
      String var1 = this.experimentalDefinitionId();

      return switch (var1) {
         case "taov:factory" -> BuildingType.FACTORY;
         case "taov:arsenal" -> BuildingType.ARSENAL;
         case "taov:harbor" -> BuildingType.HARBOR;
         case "taov:shipyard" -> BuildingType.SHIPYARD;
         case "taov:airport" -> BuildingType.AIRPORT;
         case "taov:barrack" -> BuildingType.BARRACK;
         case "taov:trade_center" -> BuildingType.TRADE_CENTER;
         default -> BuildingType.COMMON;
      };
   }
}
