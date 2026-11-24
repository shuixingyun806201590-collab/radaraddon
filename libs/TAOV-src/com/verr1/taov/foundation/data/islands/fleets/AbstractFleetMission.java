package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public abstract class AbstractFleetMission {
   public static final Serializer<AbstractFleetMission> SER = SerializeUtils.of(AbstractFleetMission::serialize, AbstractFleetMission::deserialize);
   public static String FLEET_MISSION_PREFIX = "screen.taov_core.fleet.mission";
   public boolean completed = false;

   public AbstractFleetMission(boolean completed) {
      this.completed = completed;
   }

   public abstract String typeId();

   protected void writeExtra(CompoundTag tag) {
   }

   protected void readExtra(CompoundTag tag) {
   }

   public TaovFleetData initializeFromGeneration(ServerLevel level, Vec3 startPos, TaovPlayerStatsData team) {
      return TaovFleetData.getDefault();
   }

   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      return false;
   }

   public void onShipDestroy(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level, TaovFleetData fleet) {
   }

   public void onMissionStart(ServerLevel level, TaovFleetData fleet) {
   }

   public void tickMission(ServerLevel level, TaovFleetData fleet) {
   }

   public boolean onMissionFail(ServerLevel level, TaovFleetData fleet) {
      return true;
   }

   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      return true;
   }

   public List<Component> getDisplayText() {
      return new ArrayList<>();
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("id", this.typeId());
      tag.m_128379_("completed", this.completed);
      CompoundTag extra = new CompoundTag();
      this.writeExtra(extra);
      tag.m_128365_("extra", extra);
      return tag;
   }

   public static AbstractFleetMission deserialize(CompoundTag tag) {
      String id = tag.m_128461_("id");
      boolean completed = tag.m_128471_("completed");
      AbstractFleetMission mission = TaovFleetMissions.create(id, completed);
      mission.readExtra(tag.m_128469_("extra"));
      return mission;
   }

   public AbstractFleetMission copy() {
      return (AbstractFleetMission)SER.deserialize(this.serialize());
   }
}
