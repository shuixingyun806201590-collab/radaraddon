package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public abstract class Condition implements Node {
   @Override
   public Status execute(Blackboard blackboard) {
      return this.check(blackboard) ? Status.SUCCESS : Status.FAILURE;
   }

   protected abstract boolean check(Blackboard var1);
}
