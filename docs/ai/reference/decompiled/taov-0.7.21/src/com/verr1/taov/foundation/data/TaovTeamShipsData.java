package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class TaovTeamShipsData {
   public static final Serializer<TaovTeamShipsData> SER = SerializeUtils.of(TaovTeamShipsData::serialize, TaovTeamShipsData::deserialize);
   public long shipId;
   public String teamId;
   public String displayName;
   public double mass;
   public double maxMass;
   public double minMass;
   public boolean qualified;
   public long serviceTime;
   public BlockPos harborPos = BlockPos.f_121853_;
   public boolean hasHarbor;

   public TaovTeamShipsData(
      long shipId,
      String teamId,
      String displayName,
      double mass,
      double maxMass,
      double minMass,
      boolean qualified,
      long serviceTime,
      BlockPos harborPos,
      boolean hasHarbor
   ) {
      this.shipId = shipId;
      this.teamId = teamId;
      this.displayName = displayName;
      this.mass = mass;
      this.maxMass = maxMass;
      this.minMass = minMass;
      this.qualified = qualified;
      this.serviceTime = serviceTime;
      this.harborPos = harborPos;
      this.hasHarbor = hasHarbor;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("shipId", SerializeUtils.LONG.serialize(this.shipId))
         .withCompound("teamId", SerializeUtils.STRING.serialize(this.teamId))
         .withCompound("displayName", SerializeUtils.STRING.serialize(this.displayName))
         .withCompound("mass", SerializeUtils.DOUBLE.serialize(this.mass))
         .withCompound("maxMass", SerializeUtils.DOUBLE.serialize(this.maxMass))
         .withCompound("minMass", SerializeUtils.DOUBLE.serialize(this.minMass))
         .withCompound("qualified", SerializeUtils.BOOLEAN.serialize(this.qualified))
         .withCompound("serviceTime", SerializeUtils.LONG.serialize(this.serviceTime))
         .withCompound("harborPos", SerializeUtils.BLOCK_POS.serialize(this.harborPos))
         .withCompound("hasHarbor", SerializeUtils.BOOLEAN.serialize(this.hasHarbor))
         .build();
   }

   public static TaovTeamShipsData deserialize(CompoundTag tag) {
      return new TaovTeamShipsData(
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("shipId")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("teamId")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("displayName")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("mass")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("maxMass")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("minMass")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("qualified")),
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("serviceTime")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("harborPos")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("hasHarbor"))
      );
   }

   public static TaovTeamShipsData getDefault() {
      return new TaovTeamShipsData(0L, "", "ship", 0.0, 0.0, -1.0, true, 0L, BlockPos.f_121853_, false);
   }
}
