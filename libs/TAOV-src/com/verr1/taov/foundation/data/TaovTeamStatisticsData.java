package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class TaovTeamStatisticsData {
   public static final Serializer<TaovTeamStatisticsData> SER = SerializeUtils.of(TaovTeamStatisticsData::serialize, TaovTeamStatisticsData::deserialize);
   public int destroyedShips;
   public int strengthShipDamage;
   public int destroyShipStrength;
   public int destroyedAircrafts;

   public TaovTeamStatisticsData(int destroyedShips, int strengthShipDamage, int destroyShipStrength, int destroyedAircrafts) {
      this.destroyedShips = destroyedShips;
      this.strengthShipDamage = strengthShipDamage;
      this.destroyShipStrength = destroyShipStrength;
      this.destroyedAircrafts = destroyedAircrafts;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("destroyedShips", SerializeUtils.INT.serialize(this.destroyedShips))
         .withCompound("strengthShipDamage", SerializeUtils.INT.serialize(this.strengthShipDamage))
         .withCompound("destroyShipStrength", SerializeUtils.INT.serialize(this.destroyShipStrength))
         .withCompound("destroyedAircrafts", SerializeUtils.INT.serialize(this.destroyedAircrafts))
         .build();
   }

   public static TaovTeamStatisticsData deserialize(CompoundTag tag) {
      return new TaovTeamStatisticsData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("destroyedShips")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("strengthShipDamage")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("destroyShipStrength")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("destroyedAircrafts"))
      );
   }

   public static TaovTeamStatisticsData getDefault() {
      return new TaovTeamStatisticsData(0, 0, 0, 0);
   }
}
