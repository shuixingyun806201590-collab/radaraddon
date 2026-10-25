package com.verr1.taov.entities.npcs.crew;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class CrewProperties {
   public static final Serializer<CrewProperties> SER = SerializeUtils.of(CrewProperties::serialize, CrewProperties::deserialize);
   public double saturation;
   public double sanitary;
   public CrewProfession profession;
   public CrewAttributes crewAttributes;
   public int experience;
   public int professionLevel;
   public String belongTeam = "";

   CrewProperties(
      double saturation, double sanitary, CrewProfession profession, CrewAttributes crewAttributes, int experience, int professionLevel, String belongTeam
   ) {
      this.saturation = saturation;
      this.sanitary = sanitary;
      this.profession = profession;
      this.crewAttributes = crewAttributes;
      this.experience = experience;
      this.professionLevel = professionLevel;
      this.belongTeam = belongTeam;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128347_("Saturation", this.saturation);
      tag.m_128365_("Profession", SerializeUtils.ofEnum(CrewProfession.class).serialize(this.profession));
      tag.m_128365_("CrewAttributes", CrewAttributes.SER.serialize(this.crewAttributes));
      tag.m_128405_("Experience", this.experience);
      tag.m_128405_("ProfessionLevel", this.professionLevel);
      tag.m_128347_("Sanitary", this.sanitary);
      tag.m_128359_("belongTeam", this.belongTeam);
      return tag;
   }

   public static CrewProperties deserialize(CompoundTag tag) {
      return new CrewProperties(
         tag.m_128459_("Saturation"),
         tag.m_128459_("Sanitary"),
         (CrewProfession)SerializeUtils.ofEnum(CrewProfession.class).deserialize(tag.m_128469_("Profession")),
         (CrewAttributes)CrewAttributes.SER.deserialize(tag.m_128469_("CrewAttributes")),
         tag.m_128451_("Experience"),
         tag.m_128451_("ProfessionLevel"),
         tag.m_128461_("belongTeam")
      );
   }

   public static CrewProperties getDefault() {
      return new CrewProperties(0.0, 0.0, CrewProfession.ROOKIE, CrewAttributes.getDefault(), 0, 0, "");
   }
}
