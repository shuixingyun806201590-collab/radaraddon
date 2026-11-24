package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugAction;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public final class MaintainDogfightTargetingScorersAction extends DebugAction {
   @AIModule("dogfightTransition")
   private final DogfightTransitionConfig transitionConfig = new DogfightTransitionConfig();
   @AIModule("dogfightTargeting")
   private final DogfightTargetingScoreConfig scoreConfig = new DogfightTargetingScoreConfig();

   public MaintainDogfightTargetingScorersAction(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected Status performDebug(Blackboard blackboard) {
      DogfightTargetingScoreMemory memory = blackboard.computeIfAbsent(DogfightDecisionKeys.TARGETING_SCORE_MEMORY, DogfightTargetingScoreMemory::new);
      this.runtime.setTargetScoreModifier(new DogfightTargetScoreModifier(this.transitionConfig, this.scoreConfig, memory));
      this.runtime.setThreatScoreModifier(new DogfightThreatScoreModifier(this.transitionConfig, this.scoreConfig, memory));
      this.traceDetail("memory", blackboard, new String[]{"attackMem=" + memory.rememberedAttackKey()});
      return Status.SUCCESS;
   }

   @Override
   protected String[] statusMessages(Status status, Blackboard blackboard) {
      DogfightTargetingScoreMemory memory = blackboard.get(DogfightDecisionKeys.TARGETING_SCORE_MEMORY);
      return new String[]{
         "attackMem=" + (memory == null ? "" : memory.rememberedAttackKey()),
         "selected=" + this.runtime.targetingFrame().selectedKey(),
         "threat=" + this.runtime.targetingFrame().threatKey()
      };
   }
}
