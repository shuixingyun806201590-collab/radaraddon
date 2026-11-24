package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public class PatrolFleetMission extends AbstractFleetMission {
   public static final String ID = "taov:patrol";

   public PatrolFleetMission(boolean completed) {
      super(completed);
   }

   public static PatrolFleetMission of() {
      return new PatrolFleetMission(false);
   }

   @Override
   public String typeId() {
      return "taov:patrol";
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
   }

   @Override
   protected void readExtra(CompoundTag tag) {
   }

   @Override
   public TaovFleetData initializeFromGeneration(ServerLevel level, Vec3 startPos, TaovPlayerStatsData team) {
      return super.initializeFromGeneration(level, startPos, team);
   }

   @Override
   public void onMissionStart(ServerLevel level, TaovFleetData fleet) {
   }

   @Override
   public void tickMission(ServerLevel level, TaovFleetData fleet) {
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      super.onMissionEnd(level, fleet);
      if (fleet.hasFaction) {
         fleet.anchored = true;
         return true;
      } else {
         return true;
      }
   }
}
