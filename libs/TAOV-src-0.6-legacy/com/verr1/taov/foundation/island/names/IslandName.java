package com.verr1.taov.foundation.island.names;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class IslandName {
   public static final Serializer<IslandName> SER = SerializeUtils.of(IslandName::serialize, IslandName::deserialize);
   public String name = "default";

   public IslandName() {
   }

   public IslandName(String name) {
      this.name = name;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("name", this.name);
      return tag;
   }

   public static IslandName deserialize(CompoundTag tag) {
      IslandName o = new IslandName();
      o.name = tag.m_128461_("name");
      return o;
   }

   @Override
   public String toString() {
      return "IslandShipdockUnit{name='" + this.name + "'}";
   }
}
