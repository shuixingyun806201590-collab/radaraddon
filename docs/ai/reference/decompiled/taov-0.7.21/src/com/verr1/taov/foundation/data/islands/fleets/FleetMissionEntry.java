package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.foundation.data.islands.TaovFactionData;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

public class FleetMissionEntry {
   public final String missionId;
   public final double weight;

   private FleetMissionEntry(String missionId, double weight) {
      this.missionId = missionId;
      this.weight = weight;
   }

   public static FleetMissionEntry of(String missionId, double weight) {
      return new FleetMissionEntry(missionId, weight);
   }

   public static boolean rollAndDispatchForFaction(List<FleetMissionEntry> entries, TaovFactionData owner, ServerLevel level) {
      double totalWeight = 0.0;

      for (FleetMissionEntry entry : entries) {
         totalWeight += entry.weight;
      }

      if (totalWeight <= 0.0) {
         return false;
      } else {
         double r = Math.random() * totalWeight;

         for (FleetMissionEntry entry : entries) {
            r -= entry.weight;
            if (r < 0.0) {
               AbstractFleetMission mission = TaovFleetMissions.create(entry.missionId, false);
               return mission.initializeFromFaction(owner, level);
            }
         }

         return false;
      }
   }
}
