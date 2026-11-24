package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.type.world.WorldStatus;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovWorldStatsData {
   public static final Serializer<TaovWorldStatsData> SER = SerializeUtils.of(TaovWorldStatsData::serialize, TaovWorldStatsData::deserialize);
   public double enemyStrengthModifier;
   public double stockAmplitudeModifier;
   @NotNull
   public WorldStatus currentWorldStatus;
   @NotNull
   public WorldStatus nextWorldStatus;
   public int days;

   public TaovWorldStatsData(
      double enemyStrengthModifier, double stockAmplitudeModifier, @NotNull WorldStatus currentWorldStatus, @NotNull WorldStatus nextWorldStatus, int days
   ) {
      this.enemyStrengthModifier = enemyStrengthModifier;
      this.stockAmplitudeModifier = Objects.requireNonNull(stockAmplitudeModifier);
      this.currentWorldStatus = Objects.requireNonNull(currentWorldStatus);
      this.nextWorldStatus = Objects.requireNonNull(nextWorldStatus);
      this.days = days;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("enemyStrengthModifier", SerializeUtils.DOUBLE.serialize(this.enemyStrengthModifier))
         .withCompound("stockAmplitudeModifier", SerializeUtils.DOUBLE.serialize(this.stockAmplitudeModifier))
         .withCompound("currentWorldStatus", SerializeUtils.ofEnum(WorldStatus.class).serialize(this.currentWorldStatus))
         .withCompound("nextWorldStatus", SerializeUtils.ofEnum(WorldStatus.class).serialize(this.nextWorldStatus))
         .withCompound("days", SerializeUtils.INT.serialize(this.days))
         .build();
   }

   public static TaovWorldStatsData deserialize(CompoundTag tag) {
      return new TaovWorldStatsData(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("enemyStrengthModifier")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("stockAmplitudeModifier")),
         (WorldStatus)SerializeUtils.ofEnum(WorldStatus.class).deserialize(tag.m_128469_("currentWorldStatus")),
         (WorldStatus)SerializeUtils.ofEnum(WorldStatus.class).deserialize(tag.m_128469_("nextWorldStatus")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("days"))
      );
   }
}
