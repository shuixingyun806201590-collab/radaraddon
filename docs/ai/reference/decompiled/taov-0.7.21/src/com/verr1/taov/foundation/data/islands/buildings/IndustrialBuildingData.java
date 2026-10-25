package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class IndustrialBuildingData extends BuildingData {
   public IndustryType industry_type = IndustryType.randomType();

   public IndustrialBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("industryType", SerializeUtils.ofEnum(IndustryType.class).serialize(this.industry_type));
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.industry_type = (IndustryType)SerializeUtils.ofEnum(IndustryType.class).deserialize(tag.m_128469_("industryType"));
   }
}
