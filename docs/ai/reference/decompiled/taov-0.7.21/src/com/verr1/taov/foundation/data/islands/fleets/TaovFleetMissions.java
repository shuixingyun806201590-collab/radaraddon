package com.verr1.taov.foundation.data.islands.fleets;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public final class TaovFleetMissions {
   private static final Map<String, Function<Boolean, AbstractFleetMission>> REGISTRY = new HashMap<>();
   private static boolean bootstrapped = false;

   public static void register(String id, Function<Boolean, AbstractFleetMission> factory) {
      REGISTRY.put(id, factory);
   }

   public static void bootstrap() {
      if (!bootstrapped) {
         bootstrapped = true;
         register("taov:patrol", PatrolFleetMission::new);
         register("taov:conquer", ConquerFleetMission::new);
         register("taov:salvage_island", SalvageIslandFleetMission::new);
         register("taov:trade", TradeFleetMission::new);
         register("taov:tech_transist", TechTransistFleetMission::new);
         register("taov:attack_safespot", AttackSafespotFleetMission::new);
         register("taov:pacification", PacificationFleetMission::new);
         register("taov:pirate_strike", PirateStrikeFleetMission::new);
         register("taov:pirate_salvage", PirateSalvageMission::new);
         register("taov:resource", ResourceFleetMission::new);
      }
   }

   public static AbstractFleetMission create(String id, boolean completed) {
      Function<Boolean, AbstractFleetMission> f = REGISTRY.get(id);
      if (f == null) {
         throw new IllegalArgumentException("Unknown fleet mission type: " + id);
      } else {
         return f.apply(completed);
      }
   }
}
