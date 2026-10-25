package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public abstract class Action implements Node {
   @Override
   public Status execute(Blackboard blackboard) {
      return this.perform(blackboard);
   }

   protected abstract Status perform(Blackboard var1);
}
