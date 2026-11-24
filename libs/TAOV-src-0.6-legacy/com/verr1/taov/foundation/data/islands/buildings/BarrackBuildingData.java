package com.verr1.taov.foundation.data.islands.buildings;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class BarrackBuildingData extends BuildingData {
   public BarrackBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
   }

   @Override
   protected void readExtra(CompoundTag tag) {
   }
}
