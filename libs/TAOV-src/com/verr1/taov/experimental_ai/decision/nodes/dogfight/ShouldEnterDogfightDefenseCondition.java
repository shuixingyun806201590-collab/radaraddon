package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.unstable.ai.core.Blackboard;
import java.util.Locale;

public final class ShouldEnterDogfightDefenseCondition extends DebugCondition {
   @AIModule("dogfightTransition")
   private final DogfightTransitionConfig config = new DogfightTransitionConfig();

   public ShouldEnterDogfightDefenseCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      return this.runtime.dogfightObservation(blackboard, this.config).shouldEnterDefense();
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      DogfightTacticalObservation obs = this.runtime.dogfightObservation(blackboard, this.config);
      return new String[]{
         "attack=" + this.runtime.targetingFrame().selectedKey(),
         "threat=" + this.runtime.targetingFrame().threatKey(),
         "same=" + obs.snapshot().sameContact(),
         "hard=" + obs.hardDefenseThreat(),
         String.format(
            Locale.ROOT,
            "rear=%.2f rearClose=%.2f rearLowLos=%.2f",
            obs.threatEnterWindow().rearFrac(),
            obs.threatEnterWindow().rearCloseFrac(),
            obs.threatEnterWindow().rearLowLosFrac()
         )
      };
   }
}
