package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class FactionProperties {
   public static final Serializer<FactionProperties> SER = SerializeUtils.of(FactionProperties::serialize, FactionProperties::deserialize);
   public double techLevel;
   public double industryLevel;
   public double economyLevel;
   public int vault;
   public int availableShipStrength;
   public double militaryLevel;
   public double agriculturalLevel;

   public FactionProperties(
      double techLevel, double industryLevel, double economyLevel, int vault, int availableShipStrength, double militaryLevel, double agriculturalLevel
   ) {
      this.techLevel = techLevel;
      this.industryLevel = industryLevel;
      this.economyLevel = economyLevel;
      this.vault = vault;
      this.availableShipStrength = availableShipStrength;
      this.militaryLevel = militaryLevel;
      this.agriculturalLevel = agriculturalLevel;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("techLevel", SerializeUtils.DOUBLE.serialize(this.techLevel))
         .withCompound("industryLevel", SerializeUtils.DOUBLE.serialize(this.industryLevel))
         .withCompound("economyLevel", SerializeUtils.DOUBLE.serialize(this.economyLevel))
         .withCompound("vault", SerializeUtils.INT.serialize(this.vault))
         .withCompound("availableShipStrength", SerializeUtils.INT.serialize(this.availableShipStrength))
         .withCompound("militaryLevel", SerializeUtils.DOUBLE.serialize(this.militaryLevel))
         .withCompound("agriculturalLevel", SerializeUtils.DOUBLE.serialize(this.agriculturalLevel))
         .build();
   }

   public static FactionProperties deserialize(CompoundTag tag) {
      return new FactionProperties(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("techLevel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("industryLevel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("economyLevel")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("vault")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("availableShipStrength")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("militaryLevel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("agriculturalLevel"))
      );
   }

   public static FactionProperties getDefault() {
      return new FactionProperties(1.0, 1.0, 1.0, 0, 0, 1.0, 1.0);
   }
}
