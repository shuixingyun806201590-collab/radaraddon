package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class IslandAttributes {
   public static final Serializer<IslandAttributes> SER = SerializeUtils.of(IslandAttributes::serialize, IslandAttributes::deserialize);
   public double aggressiveness;
   public double attractiveness;
   public double foodResource;
   public double oreResource;
   public int maxLevel;

   public IslandAttributes(double aggressiveness, double attractiveness, double foodResource, double oreResource, int maxLevel) {
      this.aggressiveness = aggressiveness;
      this.attractiveness = attractiveness;
      this.foodResource = foodResource;
      this.oreResource = oreResource;
      this.maxLevel = maxLevel;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128347_("aggressiveness", this.aggressiveness);
      tag.m_128347_("attractiveness", this.attractiveness);
      tag.m_128347_("foodResource", this.foodResource);
      tag.m_128347_("oreResource", this.oreResource);
      tag.m_128405_("maxLevel", this.maxLevel);
      return tag;
   }

   public static IslandAttributes deserialize(CompoundTag tag) {
      return tag == null
         ? null
         : new IslandAttributes(
            tag.m_128459_("aggressiveness"),
            tag.m_128459_("attractiveness"),
            tag.m_128459_("foodResource"),
            tag.m_128459_("oreResource"),
            tag.m_128451_("maxLevel")
         );
   }
}
