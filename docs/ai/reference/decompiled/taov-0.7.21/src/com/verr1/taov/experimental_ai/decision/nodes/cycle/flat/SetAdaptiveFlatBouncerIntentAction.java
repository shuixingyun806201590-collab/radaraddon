package com.verr1.taov.experimental_ai.decision.nodes.cycle.flat;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugAction;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.AdaptiveFlatBouncerIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.AdaptiveFlatBouncerIntentConfig;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public final class SetAdaptiveFlatBouncerIntentAction extends DebugAction {
   @AIModule("adaptiveFlatBouncer")
   private final AdaptiveFlatBouncerIntentConfig config = new AdaptiveFlatBouncerIntentConfig();

   public SetAdaptiveFlatBouncerIntentAction(AirDecisionRuntime runtime) {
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
            AdaptiveFlatBouncerIntent intent = new AdaptiveFlatBouncerIntent(targetKey, this.config);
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
