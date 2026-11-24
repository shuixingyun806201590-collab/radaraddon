package com.verr1.taov.experimental.decide.nodes;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AIParam;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;

public class AltitudeBelowCondition extends Condition {
   private final AirDecisionRuntime runtime;
   @AIParam(
      key = "minAltitude",
      description = "When current altitude is below this value, tree enters climb mode.",
      min = 0.0
   )
   private double minAltitude = 80.0;

   public AltitudeBelowCondition(AirDecisionRuntime runtime) {
      this.runtime = runtime;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      return this.runtime.sense().altitude() < this.minAltitude;
   }
}
