package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentProgress;
import com.verr1.taov.unstable.ai.core.Blackboard;
import java.util.Locale;

public final class DogfightRepositionCompleteCondition extends DebugCondition {
   @AIModule("dogfightTransition")
   private final DogfightTransitionConfig config = new DogfightTransitionConfig();

   public DogfightRepositionCompleteCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      if (!"DogfightRepositionIntent".equals(this.runtime.navigationFrame().intentTypeId())) {
         return false;
      } else {
         return this.runtime.navigationFrame().feedback().progress() != AirIntentProgress.RUNNING
            ? true
            : !this.runtime.dogfightObservation(blackboard, this.config).shouldStayReposition();
      }
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      DogfightTacticalObservation obs = this.runtime.dogfightObservation(blackboard, this.config);
      return new String[]{
         "intent=" + this.runtime.navigationFrame().intentTypeId(),
         "progress=" + this.runtime.navigationFrame().feedback().progress(),
         "reason=" + this.runtime.navigationFrame().feedback().reason(),
         String.format(
            Locale.ROOT,
            "front=%.2f range=%.2f passed=%.2f",
            obs.attackHoldWindow().frontFrac(),
            obs.attackHoldWindow().inRangeFrac(),
            obs.attackHoldWindow().passedFrac()
         )
      };
   }
}
