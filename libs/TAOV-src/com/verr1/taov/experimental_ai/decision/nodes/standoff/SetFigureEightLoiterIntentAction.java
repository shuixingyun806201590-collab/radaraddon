package com.verr1.taov.experimental_ai.decision.nodes.standoff;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugAction;
import com.verr1.taov.experimental_ai.navigation.intent.loiter.FigureEightLoiterIntent;
import com.verr1.taov.experimental_ai.navigation.intent.loiter.FigureEightLoiterIntentConfig;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public final class SetFigureEightLoiterIntentAction extends DebugAction {
   @AIModule("figureEightLoiter")
   private final FigureEightLoiterIntentConfig config = new FigureEightLoiterIntentConfig();

   public SetFigureEightLoiterIntentAction(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected Status performDebug(Blackboard blackboard) {
      if (this.runtime.navigation() == null) {
         return Status.FAILURE;
      } else {
         this.runtime.clearLockedAttackTarget();
         FigureEightLoiterIntent intent = new FigureEightLoiterIntent(this.config);
         this.runtime.navigation().setIntent(intent);
         this.traceDetail("intentKey", intent.intentKey(), new String[]{"reason=no_target"});
         return Status.RUNNING;
      }
   }

   @Override
   protected String[] statusMessages(Status status, Blackboard blackboard) {
      return new String[]{"target=<none>", "locked=" + this.runtime.lockedAttackTargetKey()};
   }
}
