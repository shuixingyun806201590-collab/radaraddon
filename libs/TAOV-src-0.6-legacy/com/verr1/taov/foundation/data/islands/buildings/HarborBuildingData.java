package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class HarborBuildingData extends BuildingData {
   public List<IslandShipdockUnit> harbor = new ArrayList<>();
   public int size;

   public HarborBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
      this.size = level;
   }

   @Override
   public void additionalChangeWhenUpgrade(BuildingData data) {
      super.additionalChangeWhenUpgrade(data);
      if (data instanceof HarborBuildingData hb) {
         hb.size = hb.level;
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("harbor", SerializeUtils.ofList(IslandShipdockUnit.SER).serialize(this.harbor));
      tag.m_128405_("size", this.size);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.harbor = (List<IslandShipdockUnit>)SerializeUtils.ofList(IslandShipdockUnit.SER).deserialize(tag.m_128469_("harbor"));
      this.size = tag.m_128451_("size");
   }
}
