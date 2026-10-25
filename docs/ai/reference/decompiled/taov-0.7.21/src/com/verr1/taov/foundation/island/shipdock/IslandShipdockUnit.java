package com.verr1.taov.foundation.island.shipdock;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import net.minecraft.nbt.CompoundTag;

public class IslandShipdockUnit {
   public static final Serializer<IslandShipdockUnit> SER = SerializeUtils.of(IslandShipdockUnit::serialize, IslandShipdockUnit::deserialize);
   public String namespace = "default";
   public String name = "default";
   public String vehicleType = "taov_core:default";
   public int strengthReference = 1;
   public String profession = "taov_core:default";
   public int weight = 1;
   public int generateDistance = 150;
   public int cost = 1;
   public boolean multiuse = false;

   public IslandShipdockUnit() {
   }

   public IslandShipdockUnit(
      String namespace, String name, String vehicleType, int strengthReference, String profession, int weight, int generateDistance, int cost, boolean multiuse
   ) {
      this.namespace = namespace;
      this.name = name;
      this.vehicleType = vehicleType;
      this.strengthReference = strengthReference;
      this.profession = profession;
      this.weight = weight;
      this.generateDistance = generateDistance;
      this.cost = cost;
      this.multiuse = multiuse;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("namespace", this.namespace);
      tag.m_128359_("name", this.name);
      tag.m_128359_("vehicleType", this.vehicleType);
      tag.m_128405_("strengthReference", this.strengthReference);
      tag.m_128359_("profession", this.profession);
      tag.m_128405_("weight", this.weight);
      tag.m_128405_("generateDistance", this.generateDistance);
      tag.m_128405_("cost", this.cost);
      tag.m_128379_("multiuse", this.multiuse);
      return tag;
   }

   public static IslandShipdockUnit deserialize(CompoundTag tag) {
      IslandShipdockUnit o = new IslandShipdockUnit();
      o.namespace = tag.m_128461_("namespace");
      o.name = tag.m_128461_("name");
      o.vehicleType = tag.m_128461_("vehicleType");
      o.strengthReference = tag.m_128451_("strengthReference");
      o.profession = tag.m_128461_("profession");
      o.weight = tag.m_128451_("weight");
      o.generateDistance = tag.m_128451_("generateDistance");
      o.cost = tag.m_128451_("cost");
      o.multiuse = tag.m_128471_("multiuse");
      return o;
   }

   public AIVehicleUnit toAIVehicle() {
      return new AIVehicleUnit(this.namespace, this.name, this.vehicleType, this.strengthReference, this.profession, this.weight, this.generateDistance);
   }

   @Override
   public String toString() {
      return "IslandShipdockUnit{namespace='"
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
         + ", cost="
         + this.cost
         + ", multiuse="
         + this.multiuse
         + "}";
   }

   public static IslandShipdockUnit empty() {
      return new IslandShipdockUnit("empty", "ship", "not", 0, "found", 1, 1, 1, false);
   }
}
