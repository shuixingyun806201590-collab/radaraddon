package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class TaovTeamHistoricalStatisticsData {
   public static final Serializer<TaovTeamHistoricalStatisticsData> SER = SerializeUtils.of(
      TaovTeamHistoricalStatisticsData::serialize, TaovTeamHistoricalStatisticsData::deserialize
   );
   public int totalDestroyedShips;
   public int totalStrengthShipDamage;
   public int totalDestroyShipStrength;
   public int totalDestroyedAircrafts;
   public int maxPeriodicDestroyedShips;
   public int maxPeriodicStrengthShipDamage;
   public int maxPeriodicDestroyShipStrength;
   public int maxPeriodicDestroyedAircrafts;

   public TaovTeamHistoricalStatisticsData(
      int totalDestroyedShips,
      int totalStrengthShipDamage,
      int totalDestroyShipStrength,
      int totalDestroyedAircrafts,
      int maxPeriodicDestroyedShips,
      int maxPeriodicStrengthShipDamage,
      int maxPeriodicDestroyShipStrength,
      int maxPeriodicDestroyedAircrafts
   ) {
      this.totalDestroyedShips = totalDestroyedShips;
      this.totalStrengthShipDamage = totalStrengthShipDamage;
      this.totalDestroyShipStrength = totalDestroyShipStrength;
      this.totalDestroyedAircrafts = totalDestroyedAircrafts;
      this.maxPeriodicDestroyedShips = maxPeriodicDestroyedShips;
      this.maxPeriodicStrengthShipDamage = maxPeriodicStrengthShipDamage;
      this.maxPeriodicDestroyShipStrength = maxPeriodicDestroyShipStrength;
      this.maxPeriodicDestroyedAircrafts = maxPeriodicDestroyedAircrafts;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("totalDestroyedShips", SerializeUtils.INT.serialize(this.totalDestroyedShips))
         .withCompound("totalStrengthShipDamage", SerializeUtils.INT.serialize(this.totalStrengthShipDamage))
         .withCompound("totalDestroyShipStrength", SerializeUtils.INT.serialize(this.totalDestroyShipStrength))
         .withCompound("totalDestroyedAircrafts", SerializeUtils.INT.serialize(this.totalDestroyedAircrafts))
         .withCompound("maxPeriodicDestroyedShips", SerializeUtils.INT.serialize(this.maxPeriodicDestroyedShips))
         .withCompound("maxPeriodicStrengthShipDamage", SerializeUtils.INT.serialize(this.maxPeriodicStrengthShipDamage))
         .withCompound("maxPeriodicDestroyShipStrength", SerializeUtils.INT.serialize(this.maxPeriodicDestroyShipStrength))
         .withCompound("maxPeriodicDestroyedAircrafts", SerializeUtils.INT.serialize(this.maxPeriodicDestroyedAircrafts))
         .build();
   }

   public static TaovTeamHistoricalStatisticsData deserialize(CompoundTag tag) {
      return new TaovTeamHistoricalStatisticsData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("totalDestroyedShips")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("totalStrengthShipDamage")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("totalDestroyShipStrength")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("totalDestroyedAircrafts")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxPeriodicDestroyedShips")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxPeriodicStrengthShipDamage")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxPeriodicDestroyShipStrength")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxPeriodicDestroyedAircrafts"))
      );
   }

   public static TaovTeamHistoricalStatisticsData getDefault() {
      return new TaovTeamHistoricalStatisticsData(0, 0, 0, 0, 0, 0, 0, 0);
   }
}
