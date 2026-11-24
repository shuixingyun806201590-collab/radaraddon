package com.verr1.taov.experimental_ai.decision.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;

public final class HasThreatTargetCondition extends DebugCondition {
   public HasThreatTargetCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      return this.runtime.targetingFrame().hasThreat();
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      return new String[]{"threat=" + this.runtime.targetingFrame().threatKey(), "locked=" + this.runtime.lockedThreatTargetKey()};
   }
}
