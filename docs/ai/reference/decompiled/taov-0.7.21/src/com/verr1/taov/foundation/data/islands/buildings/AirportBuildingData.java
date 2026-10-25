package com.verr1.taov.foundation.data.islands.buildings;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class AirportBuildingData extends BuildingData {
   public double fighterSize;
   public double attackerSize;
   public double bomberSize;
   public double fighters;
   public double attackers;
   public double bombers;

   public AirportBuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      super(type, pos, level, progress);
      this.fighterSize = (double)(level * 3 + 2);
      this.attackerSize = (double)(level * 2 + 2);
      this.bomberSize = (double)(level + 2);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("fighterSize", this.fighterSize);
      tag.m_128347_("attackerSize", this.attackerSize);
      tag.m_128347_("bomberSize", this.bomberSize);
      tag.m_128347_("fighters", this.fighters);
      tag.m_128347_("attackers", this.attackers);
      tag.m_128347_("bombers", this.bombers);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.fighterSize = tag.m_128459_("fighterSize");
      this.attackerSize = tag.m_128459_("attackerSize");
      this.bomberSize = tag.m_128459_("bomberSize");
      this.fighters = tag.m_128459_("fighters");
      this.attackers = tag.m_128459_("attackers");
      this.bombers = tag.m_128459_("bombers");
   }
}
