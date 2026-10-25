package com.verr1.taov.experimental_ai.decision.nodes.standoff;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentProgress;
import com.verr1.taov.experimental_ai.navigation.intent.standoff.FlatStandOffIntent;
import com.verr1.taov.experimental_ai.navigation.intent.standoff.RearStandOffIntent;
import com.verr1.taov.unstable.ai.core.Blackboard;

public final class EgressCompleteCondition extends DebugCondition {
   public EgressCompleteCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      String intentTypeId = this.runtime.navigationFrame().intentTypeId();
      boolean egressIntent = FlatStandOffIntent.class.getSimpleName().equals(intentTypeId) || RearStandOffIntent.class.getSimpleName().equals(intentTypeId);
      return egressIntent && this.runtime.navigationFrame().feedback().progress() != AirIntentProgress.RUNNING;
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      return new String[]{
         "intent=" + this.runtime.navigationFrame().intentTypeId(),
         "progress=" + this.runtime.navigationFrame().feedback().progress(),
         "reason=" + this.runtime.navigationFrame().feedback().reason()
      };
   }
}
