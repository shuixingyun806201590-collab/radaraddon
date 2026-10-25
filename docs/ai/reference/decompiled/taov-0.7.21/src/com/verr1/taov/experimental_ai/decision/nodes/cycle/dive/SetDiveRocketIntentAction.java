package com.verr1.taov.experimental_ai.decision.nodes.cycle.dive;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugAction;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.dive.DiveRocketIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.dive.DiveRocketIntentConfig;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public final class SetDiveRocketIntentAction extends DebugAction {
   @AIModule("diveRocket")
   private final DiveRocketIntentConfig config = new DiveRocketIntentConfig();

   public SetDiveRocketIntentAction(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected Status performDebug(Blackboard blackboard) {
      if (this.runtime.navigation() == null) {
         return Status.FAILURE;
      } else {
         String targetKey = this.runtime.resolveAttackTargetKey();
         if (targetKey.isBlank()) {
            return Status.FAILURE;
         } else {
            DiveRocketIntent intent = new DiveRocketIntent(targetKey, this.config);
            this.runtime.navigation().setIntent(intent);
            this.traceDetail("targetKey", targetKey, new String[]{"intent=" + intent.intentKey()});
            return Status.RUNNING;
         }
      }
   }

   @Override
   protected String[] statusMessages(Status status, Blackboard blackboard) {
      return new String[]{"target=" + this.runtime.lockedAttackTargetKey(), "selected=" + this.runtime.targetingFrame().selectedKey()};
   }
}
