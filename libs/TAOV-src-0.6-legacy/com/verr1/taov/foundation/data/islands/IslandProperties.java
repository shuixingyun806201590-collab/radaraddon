package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class IslandProperties {
   public static final Serializer<IslandProperties> SER = SerializeUtils.of(IslandProperties::serialize, IslandProperties::deserialize);
   public int islandLevel;
   public double friendliness;
   public double productivity;
   public double development;
   public double progress;
   public int vault;
   public double food;

   public IslandProperties(int islandLevel, double friendliness, double productivity, double development, double progress, int vault, double food) {
      this.islandLevel = islandLevel;
      this.friendliness = friendliness;
      this.productivity = productivity;
      this.development = development;
      this.progress = progress;
      this.vault = vault;
      this.food = food;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("islandLevel", this.islandLevel);
      tag.m_128347_("friendliness", this.friendliness);
      tag.m_128347_("productivity", this.productivity);
      tag.m_128347_("development", this.development);
      tag.m_128347_("progress", this.progress);
      tag.m_128405_("vault", this.vault);
      tag.m_128347_("food", this.food);
      return tag;
   }

   public static IslandProperties deserialize(CompoundTag tag) {
      return tag == null
         ? null
         : new IslandProperties(
            tag.m_128451_("islandLevel"),
            tag.m_128459_("friendliness"),
            tag.m_128459_("productivity"),
            tag.m_128459_("development"),
            tag.m_128459_("progress"),
            tag.m_128451_("vault"),
            tag.m_128459_("food")
         );
   }
}
