package com.verr1.taov.index;

import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.data.mission.task.DamageShipMissionTask;
import com.verr1.taov.foundation.data.mission.task.DefeatIslandMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyAircraftMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyShipAroundIslandMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyShipMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroySpecificShipMissionTask;
import com.verr1.taov.foundation.data.mission.task.IslandTradeMissionTask;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public final class TaovMissionTasks {
   private static final Map<String, Function<Boolean, AbstractMissionTask>> SIMPLE = new HashMap<>();
   private static boolean bootstrapped = false;

   public static void register(String id, Function<Boolean, AbstractMissionTask> factory) {
      SIMPLE.put(id, factory);
   }

   public static void bootstrap() {
      if (!bootstrapped) {
         bootstrapped = true;
         register(DestroyShipMissionTask.getId(), DestroyShipMissionTask::new);
         register(DamageShipMissionTask.getId(), DamageShipMissionTask::new);
         register(DestroyAircraftMissionTask.getId(), DestroyAircraftMissionTask::new);
         register(DestroySpecificShipMissionTask.getId(), DestroySpecificShipMissionTask::new);
         register(IslandTradeMissionTask.getId(), IslandTradeMissionTask::new);
         register(DestroyShipAroundIslandMissionTask.getId(), DestroyShipAroundIslandMissionTask::new);
         register(DefeatIslandMissionTask.getId(), DefeatIslandMissionTask::new);
      }
   }

   public static AbstractMissionTask create(String id, boolean completed) {
      Function<Boolean, AbstractMissionTask> f = SIMPLE.get(id);
      return f.apply(completed);
   }
}
