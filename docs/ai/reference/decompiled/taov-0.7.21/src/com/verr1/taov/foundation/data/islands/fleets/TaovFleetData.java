package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovSerializers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public class TaovFleetData {
   public static final Serializer<TaovFleetData> SER = SerializeUtils.of(TaovFleetData::serialize, TaovFleetData::deserialize);
   public long fleetId;
   public long factionId;
   public boolean hasFaction;
   public String name1;
   public String name2;
   public Vec3 pos;
   public double vel;
   public double range;
   public List<Vec3> destinations;
   public List<AIVehicleUnit> reservedShips;
   public List<AIVehicleUnit> deployedShips;
   public List<Long> deployedShipIds;
   public Map<String, Double> totalContributions;
   public AbstractFleetMission mission;
   public boolean anchored;

   public TaovFleetData(
      long fleetId,
      long factionId,
      boolean hasFaction,
      String name1,
      String name2,
      Vec3 pos,
      double vel,
      double range,
      List<Vec3> destinations,
      List<AIVehicleUnit> reservedShips,
      List<AIVehicleUnit> deployedShips,
      List<Long> deployedShipIds,
      Map<String, Double> totalContributions,
      AbstractFleetMission mission,
      boolean anchored
   ) {
      this.fleetId = fleetId;
      this.factionId = factionId;
      this.name1 = name1;
      this.name2 = name2;
      this.hasFaction = hasFaction;
      this.pos = pos;
      this.vel = vel;
      this.range = range;
      this.destinations = destinations;
      this.reservedShips = reservedShips;
      this.deployedShips = deployedShips;
      this.deployedShipIds = deployedShipIds;
      this.totalContributions = totalContributions;
      this.mission = mission;
      this.anchored = anchored;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("fleetId", SerializeUtils.LONG.serialize(this.fleetId))
         .withCompound("factionId", SerializeUtils.LONG.serialize(this.factionId))
         .withCompound("hasFaction", SerializeUtils.BOOLEAN.serialize(this.hasFaction))
         .withCompound("name1", SerializeUtils.STRING.serialize(this.name1))
         .withCompound("name2", SerializeUtils.STRING.serialize(this.name2))
         .withCompound("pos", TaovSerializers.VEC3.serialize(this.pos))
         .withCompound("vel", SerializeUtils.DOUBLE.serialize(this.vel))
         .withCompound("range", SerializeUtils.DOUBLE.serialize(this.range))
         .withCompound("destinations", SerializeUtils.ofList(TaovSerializers.VEC3).serialize(this.destinations))
         .withCompound("reservedShips", SerializeUtils.ofList(AIVehicleUnit.SER).serialize(this.reservedShips))
         .withCompound("deployedShips", SerializeUtils.ofList(AIVehicleUnit.SER).serialize(this.deployedShips))
         .withCompound("deployedShipIds", SerializeUtils.ofList(SerializeUtils.LONG).serialize(this.deployedShipIds))
         .withCompound("totalContributions", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).serialize(this.totalContributions))
         .withCompound("mission", AbstractFleetMission.SER.serialize(this.mission))
         .withCompound("anchored", SerializeUtils.BOOLEAN.serialize(this.anchored))
         .build();
   }

   public static TaovFleetData deserialize(CompoundTag tag) {
      return new TaovFleetData(
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("fleetId")),
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("factionId")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("hasFaction")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name1")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name2")),
         (Vec3)TaovSerializers.VEC3.deserialize(tag.m_128469_("pos")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("vel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("range")),
         (List<Vec3>)SerializeUtils.ofList(TaovSerializers.VEC3).deserialize(tag.m_128469_("destinations")),
         (List<AIVehicleUnit>)SerializeUtils.ofList(AIVehicleUnit.SER).deserialize(tag.m_128469_("reservedShips")),
         (List<AIVehicleUnit>)SerializeUtils.ofList(AIVehicleUnit.SER).deserialize(tag.m_128469_("deployedShips")),
         (List<Long>)SerializeUtils.ofList(SerializeUtils.LONG).deserialize(tag.m_128469_("deployedShipIds")),
         (Map<String, Double>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).deserialize(tag.m_128469_("totalContributions")),
         (AbstractFleetMission)AbstractFleetMission.SER.deserialize(tag.m_128469_("mission")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("anchored"))
      );
   }

   public static TaovFleetData getDefault() {
      return new TaovFleetData(
         TaovMathUtils.randomKey(8),
         0L,
         false,
         "",
         "",
         Vec3.f_82478_,
         1.0,
         100.0,
         new ArrayList<>(),
         new ArrayList<>(),
         new ArrayList<>(),
         new ArrayList<>(),
         new HashMap<>(),
         PatrolFleetMission.of(),
         false
      );
   }

   public void removeInReserve(AIVehicleUnit unit) {
      AIVehicleUnit toRemove = null;

      for (AIVehicleUnit reserved : this.reservedShips) {
         if (reserved.namespace.equals(unit.namespace) && reserved.name.equals(unit.name)) {
            toRemove = reserved;
            break;
         }
      }

      if (toRemove != null) {
         this.reservedShips.remove(toRemove);
      }
   }

   public void removeDeployedShip(AIVehicleBlackboard data, long id) {
      AIVehicleUnit toRemove = null;

      for (AIVehicleUnit s : this.deployedShips) {
         if (s.namespace.equals(data.namespace) && s.name.equals(data.name)) {
            toRemove = s;
            break;
         }
      }

      if (toRemove != null) {
         this.deployedShips.remove(toRemove);
      }

      this.deployedShipIds.removeIf(sx -> sx.equals(id));
      if (data.hpRemain > 0.25) {
         data.contribution = new HashMap<>();
         this.reservedShips.add(data.toVehicleUnit());
      } else {
         Map<String, Double> percentageContribution = TaovBattleUtils.percentageContribution(data);

         for (Entry<String, Double> entry : percentageContribution.entrySet()) {
            this.totalContributions.merge(entry.getKey(), entry.getValue() * (double)data.strength, Double::sum);
         }
      }
   }

   public Map<String, Double> contributionPortion() {
      Map<String, Double> portion = new HashMap<>();
      if (!this.totalContributions.isEmpty()) {
         double sum = this.totalContributions.values().stream().mapToDouble(Double::doubleValue).sum();
         if (sum > 0.0) {
            for (Entry<String, Double> entry : this.totalContributions.entrySet()) {
               portion.put(entry.getKey(), entry.getValue() / sum);
            }
         }
      }

      return portion;
   }
}
