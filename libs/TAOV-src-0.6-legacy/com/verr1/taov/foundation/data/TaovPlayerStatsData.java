package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class TaovPlayerStatsData {
   public static final Serializer<TaovPlayerStatsData> SER = SerializeUtils.of(TaovPlayerStatsData::serialize, TaovPlayerStatsData::deserialize);
   public double reputation;
   public int playerLevel;
   public double experience;
   public boolean challengePeriod;

   public TaovPlayerStatsData(double reputation, int playerLevel, double experience, boolean challengePeriod) {
      this.reputation = reputation;
      this.playerLevel = playerLevel;
      this.experience = experience;
      this.challengePeriod = challengePeriod;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("reputation", SerializeUtils.DOUBLE.serialize(this.reputation))
         .withCompound("playerLevel", SerializeUtils.INT.serialize(this.playerLevel))
         .withCompound("experience", SerializeUtils.DOUBLE.serialize(this.experience))
         .withCompound("challengePeriod", SerializeUtils.BOOLEAN.serialize(this.challengePeriod))
         .build();
   }

   public static TaovPlayerStatsData deserialize(CompoundTag tag) {
      return new TaovPlayerStatsData(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("reputation")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("playerLevel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("experience")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("challengePeriod"))
      );
   }

   public static TaovPlayerStatsData getDefault() {
      return new TaovPlayerStatsData(1.0, 0, 0.0, false);
   }
}
