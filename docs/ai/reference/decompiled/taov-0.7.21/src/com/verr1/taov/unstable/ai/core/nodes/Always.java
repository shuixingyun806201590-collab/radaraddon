package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public class Always extends Decorator {
   public Always(Node child) {
      super(child);
   }

   @Override
   public Status execute(Blackboard board) {
      this.child.execute(board);
      return Status.RUNNING;
   }
}
