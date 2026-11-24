package com.verr1.taov.experimental_ai.decision.nodes.standoff;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.intent.breakout.LocalBreakoutIntent;
import com.verr1.taov.unstable.ai.core.Blackboard;

public final class BreakoutCompleteCondition extends DebugCondition {
   public BreakoutCompleteCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      if (!LocalBreakoutIntent.class.getSimpleName().equals(this.runtime.navigationFrame().intentTypeId())) {
         return false;
      } else {
         AirIntentAdvice advice = this.runtime.navigationFrame().feedback().advice();
         return advice == AirIntentAdvice.SUCCESS || advice == AirIntentAdvice.UNLIKELY_TO_ACHIEVE;
      }
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      return new String[]{
         "intent=" + this.runtime.navigationFrame().intentTypeId(),
         "advice=" + this.runtime.navigationFrame().feedback().advice(),
         "reason=" + this.runtime.navigationFrame().feedback().reason()
      };
   }
}
