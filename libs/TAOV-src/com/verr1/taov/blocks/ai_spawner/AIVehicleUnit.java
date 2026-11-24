package com.verr1.taov.blocks.ai_spawner;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class AIVehicleUnit {
   public static final Serializer<AIVehicleUnit> SER = SerializeUtils.of(AIVehicleUnit::serialize, AIVehicleUnit::deserialize);
   public String namespace;
   public String name;
   public String vehicleType = "taov_core:default";
   public int strengthReference = 1;
   public String profession = "taov_core:default";
   public int weight = 1;
   public int generateDistance = 150;

   public AIVehicleUnit() {
   }

   public AIVehicleUnit(String namespace, String name, String vehicleType, int strengthReference, String profession, int weight, int generateDistance) {
      this.namespace = namespace;
      this.name = name;
      this.vehicleType = vehicleType;
      this.strengthReference = strengthReference;
      this.profession = profession;
      this.weight = weight;
      this.generateDistance = generateDistance;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("namespace", this.namespace);
      tag.m_128359_("name", this.name);
      tag.m_128359_("vehicleType", this.vehicleType);
      tag.m_128405_("strengthReference", this.strengthReference);
      tag.m_128359_("profession", this.profession);
      tag.m_128405_("Weight", this.weight);
      tag.m_128405_("GenerateDistance", this.generateDistance);
      return tag;
   }

   public static AIVehicleUnit deserialize(CompoundTag tag) {
      AIVehicleUnit o = new AIVehicleUnit();
      o.namespace = tag.m_128461_("namespace");
      o.name = tag.m_128461_("name");
      o.vehicleType = tag.m_128461_("vehicleType");
      o.strengthReference = tag.m_128451_("strengthReference");
      o.profession = tag.m_128461_("profession");
      o.weight = tag.m_128451_("Weight");
      o.generateDistance = tag.m_128451_("GenerateDistance");
      return o;
   }

   @Override
   public String toString() {
      return "AIVehicleUnit{namespace='"
         + this.namespace
         + "'name='"
         + this.name
         + "'vehicleType='"
         + this.vehicleType
         + "', profession='"
         + this.profession
         + "', strengthReference="
         + this.strengthReference
         + ", weight="
         + this.weight
         + ", generateDistance="
         + this.generateDistance
         + "}";
   }

   public static AIVehicleUnit getDefault() {
      return new AIVehicleUnit("you", "forgot", "to", 30, "add", 1, 150);
   }
}
