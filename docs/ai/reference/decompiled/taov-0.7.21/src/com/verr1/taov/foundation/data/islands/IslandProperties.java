package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class IslandProperties {
   public static final Serializer<IslandProperties> SER = SerializeUtils.of(IslandProperties::serialize, IslandProperties::deserialize);
   public int islandLevel;
   public double productivity;
   public double development;
   public double progress;
   public double food;
   public double stability;
   public double researchProduction;

   public IslandProperties(int islandLevel, double productivity, double development, double progress, double food, double stability, double researchProduction) {
      this.islandLevel = islandLevel;
      this.productivity = productivity;
      this.development = development;
      this.progress = progress;
      this.food = food;
      this.stability = stability;
      this.researchProduction = researchProduction;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("islandLevel", this.islandLevel);
      tag.m_128347_("productivity", this.productivity);
      tag.m_128347_("development", this.development);
      tag.m_128347_("progress", this.progress);
      tag.m_128347_("food", this.food);
      tag.m_128347_("stability", this.stability);
      tag.m_128347_("researchProduction", this.researchProduction);
      return tag;
   }

   public static IslandProperties deserialize(CompoundTag tag) {
      return tag == null
         ? null
         : new IslandProperties(
            tag.m_128451_("islandLevel"),
            tag.m_128459_("productivity"),
            tag.m_128459_("development"),
            tag.m_128459_("progress"),
            tag.m_128459_("food"),
            tag.m_128459_("stability"),
            tag.m_128459_("researchProduction")
         );
   }
}
