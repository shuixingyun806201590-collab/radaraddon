package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class IslandCargo {
   public static final Serializer<IslandCargo> SER = SerializeUtils.of(IslandCargo::serialize, IslandCargo::deserialize);
   public double buildingMaterial;
   public double luxury;
   public double mechanical_parts;
   public double ship_steel;

   public IslandCargo(double buildingMaterial, double luxury, double mechanical_parts, double ship_steel) {
      this.buildingMaterial = buildingMaterial;
      this.luxury = luxury;
      this.mechanical_parts = mechanical_parts;
      this.ship_steel = ship_steel;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128347_("buildingMaterial", this.buildingMaterial);
      tag.m_128347_("luxury", this.luxury);
      tag.m_128347_("mechanicalParts", this.mechanical_parts);
      tag.m_128347_("shipSteel", this.ship_steel);
      return tag;
   }

   public static IslandCargo deserialize(CompoundTag tag) {
      return tag == null
         ? null
         : new IslandCargo(tag.m_128459_("buildingMaterial"), tag.m_128459_("luxury"), tag.m_128459_("mechanicalParts"), tag.m_128459_("shipSteel"));
   }
}
