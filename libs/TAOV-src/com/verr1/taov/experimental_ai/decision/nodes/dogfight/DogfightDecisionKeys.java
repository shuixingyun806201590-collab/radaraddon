package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.unstable.ai.core.Address;

public final class DogfightDecisionKeys {
   public static final Address<DogfightTacticalMonitor> TACTICAL_MONITOR = new Address<>("exp.dogfight.tactical_monitor", DogfightTacticalMonitor.class);
   public static final Address<DogfightTargetingScoreMemory> TARGETING_SCORE_MEMORY = new Address<>(
      "exp.dogfight.targeting_score_memory", DogfightTargetingScoreMemory.class
   );

   private DogfightDecisionKeys() {
   }
}
