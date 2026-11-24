package com.verr1.taov.foundation.data.islands;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class TaovFactionData {
   public static final Serializer<TaovFactionData> SER = SerializeUtils.of(TaovFactionData::serialize, TaovFactionData::deserialize);
   public long factionId;
   public String name1;
   public String name2;
   public Map<String, IslandPlayerRelationData> playerRelations;
   public List<Long> islands;
   public FactionPreference factionPreference;
   public FactionProperties factionProperties;
   public int maxFleets;
   public int deployedFleets;
   public List<Long> fleets;
   public boolean hasMetropolitan;

   public TaovFactionData(
      long factionId,
      String name1,
      String name2,
      Map<String, IslandPlayerRelationData> playerRelations,
      List<Long> islands,
      FactionPreference factionPreference,
      FactionProperties factionProperties,
      int maxFleets,
      int deployedFleets,
      List<Long> fleets,
      boolean hasMetropolitan
   ) {
      this.factionId = factionId;
      this.name1 = name1;
      this.name2 = name2;
      this.playerRelations = playerRelations;
      this.islands = islands;
      this.factionPreference = factionPreference;
      this.factionProperties = factionProperties;
      this.maxFleets = maxFleets;
      this.deployedFleets = deployedFleets;
      this.fleets = fleets;
      this.hasMetropolitan = hasMetropolitan;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("factionId", SerializeUtils.LONG.serialize(this.factionId))
         .withCompound("name1", SerializeUtils.STRING.serialize(this.name1))
         .withCompound("name2", SerializeUtils.STRING.serialize(this.name2))
         .withCompound("playerRelations", SerializeUtils.ofMap(SerializeUtils.STRING, IslandPlayerRelationData.SER).serialize(this.playerRelations))
         .withCompound("islands", SerializeUtils.ofList(SerializeUtils.LONG).serialize(this.islands))
         .withCompound("factionPreference", SerializeUtils.ofEnum(FactionPreference.class).serialize(this.factionPreference))
         .withCompound("factionProperties", FactionProperties.SER.serialize(this.factionProperties))
         .withCompound("maxFleets", SerializeUtils.INT.serialize(this.maxFleets))
         .withCompound("deployedFleets", SerializeUtils.INT.serialize(this.deployedFleets))
         .withCompound("fleets", SerializeUtils.ofList(SerializeUtils.LONG).serialize(this.fleets))
         .withCompound("hasMetropolitan", SerializeUtils.BOOLEAN.serialize(this.hasMetropolitan))
         .build();
   }

   public static TaovFactionData deserialize(CompoundTag tag) {
      return new TaovFactionData(
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("factionId")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name1")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name2")),
         (Map<String, IslandPlayerRelationData>)SerializeUtils.ofMap(SerializeUtils.STRING, IslandPlayerRelationData.SER)
            .deserialize(tag.m_128469_("playerRelations")),
         (List<Long>)SerializeUtils.ofList(SerializeUtils.LONG).deserialize(tag.m_128469_("islands")),
         (FactionPreference)SerializeUtils.ofEnum(FactionPreference.class).deserialize(tag.m_128469_("factionPreference")),
         (FactionProperties)FactionProperties.SER.deserialize(tag.m_128469_("factionProperties")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxFleets")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("deployedFleets")),
         (List<Long>)SerializeUtils.ofList(SerializeUtils.LONG).deserialize(tag.m_128469_("fleets")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("hasMetropolitan"))
      );
   }

   public static TaovFactionData getDefault() {
      return new TaovFactionData(
         0L, "", "", new HashMap<>(), new ArrayList<>(), FactionPreference.PACIFISM, FactionProperties.getDefault(), 1, 0, new ArrayList<>(), false
      );
   }
}
