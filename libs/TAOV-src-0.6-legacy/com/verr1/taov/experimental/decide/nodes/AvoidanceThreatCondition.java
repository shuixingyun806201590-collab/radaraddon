package com.verr1.taov.experimental.decide.nodes;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AIParam;
import com.verr1.taov.experimental.perception.avoidance.AirAvoidancePerception;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;

public class AvoidanceThreatCondition extends Condition {
   private final AirDecisionRuntime runtime;
   @AIParam(
      key = "ttcThreshold",
      description = "Condition passes when predicted current TTC is below this threshold.",
      min = 0.0
   )
   private double ttcThreshold = 30.0;
   @AIParam(
      key = "clearanceThreshold",
      description = "Condition passes when front clearance is below this threshold.",
      min = 0.0
   )
   private double clearanceThreshold = 10.0;

   public AvoidanceThreatCondition(AirDecisionRuntime runtime) {
      this.runtime = runtime;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      AirAvoidancePerception avoidance = this.runtime.perception().avoidance();
      return !avoidance.enabled() ? false : avoidance.minCurrentTtc() < this.ttcThreshold || avoidance.frontClearance() < this.clearanceThreshold;
   }
}
