package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class TaovTeamShipdockData {
   public static final Serializer<TaovTeamShipdockData> SER = SerializeUtils.of(TaovTeamShipdockData::serialize, TaovTeamShipdockData::deserialize);
   public Map<String, AIVehicleUnit> researched;
   public List<AIVehicleUnit> reserved;
   public List<AIVehicleUnit> deployed;
   public List<Long> deployedShipId;

   public TaovTeamShipdockData(Map<String, AIVehicleUnit> researched, List<AIVehicleUnit> reserved, List<AIVehicleUnit> deployed, List<Long> deployedShipId) {
      this.researched = researched;
      this.reserved = reserved;
      this.deployed = deployed;
      this.deployedShipId = deployedShipId;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("researched", SerializeUtils.ofMap(SerializeUtils.STRING, AIVehicleUnit.SER).serialize(this.researched))
         .withCompound("reserved", SerializeUtils.ofList(AIVehicleUnit.SER).serialize(this.reserved))
         .withCompound("deployed", SerializeUtils.ofList(AIVehicleUnit.SER).serialize(this.deployed))
         .withCompound("deployedShipId", SerializeUtils.ofList(SerializeUtils.LONG).serialize(this.deployedShipId))
         .build();
   }

   public static TaovTeamShipdockData deserialize(CompoundTag tag) {
      return new TaovTeamShipdockData(
         (Map<String, AIVehicleUnit>)SerializeUtils.ofMap(SerializeUtils.STRING, AIVehicleUnit.SER).deserialize(tag.m_128469_("researched")),
         (List<AIVehicleUnit>)SerializeUtils.ofList(AIVehicleUnit.SER).deserialize(tag.m_128469_("reserved")),
         (List<AIVehicleUnit>)SerializeUtils.ofList(AIVehicleUnit.SER).deserialize(tag.m_128469_("deployed")),
         (List<Long>)SerializeUtils.ofList(SerializeUtils.LONG).deserialize(tag.m_128469_("deployedShipId"))
      );
   }

   public static TaovTeamShipdockData getDefault() {
      return new TaovTeamShipdockData(new HashMap<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
   }
}
