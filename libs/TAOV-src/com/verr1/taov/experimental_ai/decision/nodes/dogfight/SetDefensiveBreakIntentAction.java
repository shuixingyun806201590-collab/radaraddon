package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugAction;
import com.verr1.taov.experimental_ai.navigation.intent.defense.DefensiveBreakIntent;
import com.verr1.taov.experimental_ai.navigation.intent.defense.DefensiveBreakIntentConfig;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public final class SetDefensiveBreakIntentAction extends DebugAction {
   @AIModule("defensiveBreak")
   private final DefensiveBreakIntentConfig config = new DefensiveBreakIntentConfig();

   public SetDefensiveBreakIntentAction(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected Status performDebug(Blackboard blackboard) {
      if (this.runtime.navigation() == null) {
         return Status.FAILURE;
      } else {
         String targetKey = this.runtime.resolveThreatTargetKey();
         if (targetKey.isBlank()) {
            return Status.FAILURE;
         } else {
            DefensiveBreakIntent intent = new DefensiveBreakIntent(targetKey, this.config);
            this.runtime.navigation().setIntent(intent);
            this.traceDetail("targetKey", targetKey, new String[]{"intent=" + intent.intentKey()});
            return Status.RUNNING;
         }
      }
   }

   @Override
   protected String[] statusMessages(Status status, Blackboard blackboard) {
      return new String[]{"threat=" + this.runtime.lockedThreatTargetKey(), "selected=" + this.runtime.targetingFrame().threatKey()};
   }
}
