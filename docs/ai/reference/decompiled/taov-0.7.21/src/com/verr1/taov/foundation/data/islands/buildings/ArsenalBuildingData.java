package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class ArsenalBuildingData extends BuildingData {
   public ArsenalProductType product = ArsenalProductType.NOTHING;
   public int accumulated = 0;

   public ArsenalBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("arsenalType", SerializeUtils.ofEnum(ArsenalProductType.class).serialize(this.product));
      tag.m_128405_("accumulated", this.accumulated);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.product = (ArsenalProductType)SerializeUtils.ofEnum(ArsenalProductType.class).deserialize(tag.m_128469_("arsenalType"));
      this.accumulated = tag.m_128451_("accumulated");
   }
}
