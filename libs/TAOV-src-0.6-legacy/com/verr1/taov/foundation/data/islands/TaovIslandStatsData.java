package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.type.world.IslandStatus;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovIslandStatsData {
   public static final Serializer<TaovIslandStatsData> SER = SerializeUtils.of(TaovIslandStatsData::serialize, TaovIslandStatsData::deserialize);
   private static final Serializer<Map<Long, BuildingData>> BUILDING_SER = SerializeUtils.ofMap(SerializeUtils.LONG, BuildingData.SER);
   @NotNull
   public IslandAttributes attributes;
   @NotNull
   public IslandProperties properties;
   @NotNull
   public IslandCargo cargo;
   public String name;
   public String second_name;
   public int range;
   @NotNull
   public IslandStatus status;
   public int timeLeft;
   public int affectRange;
   public BlockPos pos;
   public Map<Long, BuildingData> buildings;
   public String islandStructure;

   public TaovIslandStatsData(
      @NotNull IslandAttributes attributes,
      IslandProperties properties,
      IslandCargo cargo,
      String name,
      String second_name,
      int range,
      @NotNull IslandStatus status,
      int timeLeft,
      int affectRange,
      BlockPos pos,
      Map<Long, BuildingData> buildings,
      String islandStructure
   ) {
      this.attributes = Objects.requireNonNull(attributes);
      this.properties = Objects.requireNonNull(properties);
      this.cargo = Objects.requireNonNull(cargo);
      this.name = name;
      this.second_name = second_name;
      this.range = range;
      this.status = Objects.requireNonNull(status);
      this.timeLeft = timeLeft;
      this.affectRange = affectRange;
      this.pos = Objects.requireNonNull(pos);
      this.buildings = buildings;
      this.islandStructure = islandStructure;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("attributes", this.attributes.serialize())
         .withCompound("properties", IslandProperties.SER.serialize(this.properties))
         .withCompound("cargo", IslandCargo.SER.serialize(this.cargo))
         .withCompound("name", SerializeUtils.STRING.serialize(this.name))
         .withCompound("secondName", SerializeUtils.STRING.serialize(this.second_name))
         .withCompound("range", SerializeUtils.INT.serialize(this.range))
         .withCompound("status", SerializeUtils.ofEnum(IslandStatus.class).serialize(this.status))
         .withCompound("timeLeft", SerializeUtils.INT.serialize(this.timeLeft))
         .withCompound("affectRange", SerializeUtils.INT.serialize(this.affectRange))
         .withCompound("pos", SerializeUtils.BLOCK_POS.serialize(this.pos))
         .withCompound("buildings", BUILDING_SER.serialize(this.buildings))
         .withCompound("islandStructure", SerializeUtils.STRING.serialize(this.islandStructure))
         .build();
   }

   public static TaovIslandStatsData deserialize(CompoundTag tag) {
      return new TaovIslandStatsData(
         IslandAttributes.deserialize(tag.m_128469_("attributes")),
         (IslandProperties)IslandProperties.SER.deserialize(tag.m_128469_("properties")),
         (IslandCargo)IslandCargo.SER.deserialize(tag.m_128469_("cargo")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("secondName")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("range")),
         (IslandStatus)SerializeUtils.ofEnum(IslandStatus.class).deserialize(tag.m_128469_("status")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("timeLeft")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("affectRange")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("pos")),
         (Map<Long, BuildingData>)BUILDING_SER.deserialize(tag.m_128469_("buildings")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("islandStructure"))
      );
   }
}
