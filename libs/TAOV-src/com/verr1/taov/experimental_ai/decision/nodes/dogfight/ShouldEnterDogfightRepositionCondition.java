package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.unstable.ai.core.Blackboard;
import java.util.Locale;

public final class ShouldEnterDogfightRepositionCondition extends DebugCondition {
   @AIModule("dogfightTransition")
   private final DogfightTransitionConfig config = new DogfightTransitionConfig();

   public ShouldEnterDogfightRepositionCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      return this.runtime.dogfightObservation(blackboard, this.config).shouldEnterReposition();
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      DogfightTacticalObservation obs = this.runtime.dogfightObservation(blackboard, this.config);
      return new String[]{
         "attack=" + this.runtime.targetingFrame().selectedKey(),
         "threat=" + this.runtime.targetingFrame().threatKey(),
         String.format(
            Locale.ROOT,
            "front=%.2f range=%.2f passed=%.2f",
            obs.attackEnterWindow().frontFrac(),
            obs.attackEnterWindow().inRangeFrac(),
            obs.attackEnterWindow().passedFrac()
         )
      };
   }
}
