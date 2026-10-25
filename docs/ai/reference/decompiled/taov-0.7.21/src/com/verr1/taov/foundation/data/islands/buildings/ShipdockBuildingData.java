package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class ShipdockBuildingData extends BuildingData {
   public IslandShipdockUnit shipdock = new IslandShipdockUnit();
   public double completion = 0.0;
   public boolean isEmpty = true;
   public boolean isOrder = false;
   public String orderTeam = "none";

   public ShipdockBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("shipdock", IslandShipdockUnit.SER.serialize(this.shipdock));
      tag.m_128347_("completion", this.completion);
      tag.m_128379_("isEmpty", this.isEmpty);
      tag.m_128379_("isOrder", this.isOrder);
      tag.m_128359_("orderTeam", this.orderTeam);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.shipdock = (IslandShipdockUnit)IslandShipdockUnit.SER.deserialize(tag.m_128469_("shipdock"));
      this.completion = tag.m_128459_("completion");
      this.isEmpty = tag.m_128471_("isEmpty");
      this.isOrder = tag.m_128471_("isOrder");
      this.orderTeam = tag.m_128461_("orderTeam");
   }
}
