package com.verr1.taov.entities.npcs.crew;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class RecruitableCrew {
   public static final Serializer<RecruitableCrew> SER = SerializeUtils.of(RecruitableCrew::serialize, RecruitableCrew::deserialize);
   public int price;
   public CrewProperties crewProperties;

   public RecruitableCrew(int price, CrewProperties property) {
      this.price = price;
      this.crewProperties = property;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("price", this.price);
      tag.m_128365_("crewProperties", CrewProperties.SER.serialize(this.crewProperties));
      return tag;
   }

   public static RecruitableCrew deserialize(CompoundTag tag) {
      return new RecruitableCrew(tag.m_128451_("price"), (CrewProperties)CrewProperties.SER.deserialize(tag.m_128469_("crewProperties")));
   }

   public static RecruitableCrew getDefault() {
      return new RecruitableCrew(0, CrewProperties.getDefault());
   }
}
