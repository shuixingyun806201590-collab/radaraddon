package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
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
   public WorldPeriodicalProperties worldPeriodicalProperties;
   public int days;
   public double threateness = 0.0;
   public int factionMaxLevel = 3;

   public TaovWorldStatsData(
      double enemyStrengthModifier,
      double stockAmplitudeModifier,
      @NotNull WorldStatus currentWorldStatus,
      @NotNull WorldStatus nextWorldStatus,
      WorldPeriodicalProperties worldPeriodicalProperties,
      int days,
      double threateness,
      int factionMaxLevel
   ) {
      this.enemyStrengthModifier = enemyStrengthModifier;
      this.stockAmplitudeModifier = Objects.requireNonNull(stockAmplitudeModifier);
      this.currentWorldStatus = Objects.requireNonNull(currentWorldStatus);
      this.nextWorldStatus = Objects.requireNonNull(nextWorldStatus);
      this.worldPeriodicalProperties = Objects.requireNonNull(worldPeriodicalProperties);
      this.days = days;
      this.threateness = threateness;
      this.factionMaxLevel = factionMaxLevel;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("enemyStrengthModifier", SerializeUtils.DOUBLE.serialize(this.enemyStrengthModifier))
         .withCompound("stockAmplitudeModifier", SerializeUtils.DOUBLE.serialize(this.stockAmplitudeModifier))
         .withCompound("currentWorldStatus", SerializeUtils.ofEnum(WorldStatus.class).serialize(this.currentWorldStatus))
         .withCompound("nextWorldStatus", SerializeUtils.ofEnum(WorldStatus.class).serialize(this.nextWorldStatus))
         .withCompound("worldPeriodicalProperties", WorldPeriodicalProperties.SER.serialize(this.worldPeriodicalProperties))
         .withCompound("days", SerializeUtils.INT.serialize(this.days))
         .withCompound("threateness", SerializeUtils.DOUBLE.serialize(this.threateness))
         .withCompound("factionMaxLevel", SerializeUtils.INT.serialize(this.factionMaxLevel))
         .build();
   }

   public static TaovWorldStatsData deserialize(CompoundTag tag) {
      return new TaovWorldStatsData(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("enemyStrengthModifier")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("stockAmplitudeModifier")),
         (WorldStatus)SerializeUtils.ofEnum(WorldStatus.class).deserialize(tag.m_128469_("currentWorldStatus")),
         (WorldStatus)SerializeUtils.ofEnum(WorldStatus.class).deserialize(tag.m_128469_("nextWorldStatus")),
         (WorldPeriodicalProperties)WorldPeriodicalProperties.SER.deserialize(tag.m_128469_("worldPeriodicalProperties")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("days")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("threateness")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("factionMaxLevel"))
      );
   }

   public void limitAllProperties() {
      this.worldPeriodicalProperties.limitAll();
   }
}
