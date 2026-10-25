package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentProgress;
import com.verr1.taov.unstable.ai.core.Blackboard;
import java.util.Locale;

public final class DogfightDefenseCompleteCondition extends DebugCondition {
   @AIModule("dogfightTransition")
   private final DogfightTransitionConfig config = new DogfightTransitionConfig();

   public DogfightDefenseCompleteCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      if (!DogfightIntentTypes.DEFENSE.equals(this.runtime.navigationFrame().intentTypeId())) {
         return false;
      } else {
         return this.runtime.navigationFrame().feedback().progress() != AirIntentProgress.RUNNING
            ? true
            : !this.runtime.dogfightObservation(blackboard, this.config).shouldStayDefense();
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
            "rear=%.2f rearClose=%.2f rearLowLos=%.2f",
            obs.threatHoldWindow().rearFrac(),
            obs.threatHoldWindow().rearCloseFrac(),
            obs.threatHoldWindow().rearLowLosFrac()
         )
      };
   }
}
