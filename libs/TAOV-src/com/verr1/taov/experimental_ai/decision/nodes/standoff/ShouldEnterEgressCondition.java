package com.verr1.taov.experimental_ai.decision.nodes.standoff;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.DebugCondition;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.dive.DiveBombIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.dive.DiveRocketIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.AdaptiveFlatBouncerIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.AdaptiveFlatTorpedoIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatBombIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatBouncerIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatRocketIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatTorpedoIntent;
import com.verr1.taov.experimental_ai.navigation.intent.pursuit.FlatBallisticPursuitIntent;
import com.verr1.taov.experimental_ai.navigation.intent.pursuit.FlatRocketPursuitIntent;
import com.verr1.taov.unstable.ai.core.Blackboard;

public final class ShouldEnterEgressCondition extends DebugCondition {
   public ShouldEnterEgressCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      if (!this.runtime.targetingFrame().hasTarget()) {
         return false;
      } else {
         String intentTypeId = this.runtime.navigationFrame().intentTypeId();
         boolean bombRunIntent = FlatBombIntent.class.getSimpleName().equals(intentTypeId)
            || FlatRocketIntent.class.getSimpleName().equals(intentTypeId)
            || FlatTorpedoIntent.class.getSimpleName().equals(intentTypeId)
            || AdaptiveFlatTorpedoIntent.class.getSimpleName().equals(intentTypeId)
            || FlatBouncerIntent.class.getSimpleName().equals(intentTypeId)
            || AdaptiveFlatBouncerIntent.class.getSimpleName().equals(intentTypeId)
            || FlatRocketPursuitIntent.class.getSimpleName().equals(intentTypeId)
            || FlatBallisticPursuitIntent.class.getSimpleName().equals(intentTypeId)
            || DiveBombIntent.class.getSimpleName().equals(intentTypeId)
            || DiveRocketIntent.class.getSimpleName().equals(intentTypeId);
         return bombRunIntent
            && (
               this.runtime.navigationFrame().feedback().advice() == AirIntentAdvice.SUCCESS
                  || this.runtime.navigationFrame().feedback().advice() == AirIntentAdvice.TURN_DEAD_ZONE
            );
      }
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      return new String[]{
         "intent=" + this.runtime.navigationFrame().intentTypeId(),
         "advice=" + this.runtime.navigationFrame().feedback().advice(),
         "target=" + this.runtime.targetingFrame().selectedKey()
      };
   }
}
