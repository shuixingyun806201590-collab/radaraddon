package com.verr1.taov.experimental_ai.decision.nodes.standoff;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugAction;
import com.verr1.taov.experimental_ai.navigation.intent.breakout.LocalBreakoutIntent;
import com.verr1.taov.experimental_ai.navigation.intent.breakout.LocalBreakoutIntentConfig;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public final class SetLocalBreakoutIntentAction extends DebugAction {
   @AIModule("localBreakout")
   private final LocalBreakoutIntentConfig config = new LocalBreakoutIntentConfig();

   public SetLocalBreakoutIntentAction(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected Status performDebug(Blackboard blackboard) {
      if (this.runtime.navigation() == null) {
         return Status.FAILURE;
      } else {
         LocalBreakoutIntent intent = new LocalBreakoutIntent(this.config);
         this.runtime.navigation().setIntent(intent);
         this.traceDetail("intentKey", intent.intentKey(), new String[]{"reason=" + this.runtime.navigationFrame().feedback().reason()});
         return Status.RUNNING;
      }
   }

   @Override
   protected String[] statusMessages(Status status, Blackboard blackboard) {
      return new String[]{"advice=" + this.runtime.navigationFrame().feedback().advice(), "reason=" + this.runtime.navigationFrame().feedback().reason()};
   }
}
