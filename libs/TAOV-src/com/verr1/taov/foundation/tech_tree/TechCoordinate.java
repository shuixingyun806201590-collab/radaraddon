package com.verr1.taov.foundation.tech_tree;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public record TechCoordinate(int techLevel, int techNumber) {
   public static final Serializer<TechCoordinate> SER = SerializeUtils.of(TechCoordinate::serialize, TechCoordinate::deserialize);

   public long toLong() {
      return (long)this.techLevel << 32 | (long)this.techNumber & 4294967295L;
   }

   public static TechCoordinate fromLong(long value) {
      int x = (int)(value >> 32);
      int y = (int)value;
      return new TechCoordinate(x, y);
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("techLevel", this.techLevel);
      tag.m_128405_("techNumber", this.techNumber);
      return tag;
   }

   public static TechCoordinate deserialize(CompoundTag tag) {
      return new TechCoordinate(tag.m_128451_("techLevel"), tag.m_128451_("techNumber"));
   }
}
