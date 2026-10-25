package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class MinerBuildingData extends BuildingData {
   public MinerResourceType resourceType = MinerResourceType.randomType();
   public double richness = 0.5;
   public int accumulated = 0;

   public MinerBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("resourceType", SerializeUtils.ofEnum(MinerResourceType.class).serialize(this.resourceType));
      tag.m_128347_("richness", this.richness);
      tag.m_128405_("accumulated", this.accumulated);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.resourceType = (MinerResourceType)SerializeUtils.ofEnum(MinerResourceType.class).deserialize(tag.m_128469_("resourceType"));
      this.richness = tag.m_128459_("richness");
      this.accumulated = tag.m_128451_("accumulated");
   }
}
