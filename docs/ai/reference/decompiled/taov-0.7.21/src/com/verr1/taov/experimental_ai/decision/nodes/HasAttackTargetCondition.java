package com.verr1.taov.experimental_ai.decision.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;

public final class HasAttackTargetCondition extends DebugCondition {
   public HasAttackTargetCondition(AirDecisionRuntime runtime) {
      super(runtime);
   }

   @Override
   protected boolean checkDebug(Blackboard blackboard) {
      return this.runtime.targetingFrame().hasTarget();
   }

   @Override
   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      return new String[]{"selected=" + this.runtime.targetingFrame().selectedKey(), "locked=" + this.runtime.lockedAttackTargetKey()};
   }
}
