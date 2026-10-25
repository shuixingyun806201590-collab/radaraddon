package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;

public abstract class InterruptibleAction extends Action implements Interruptible {
   protected boolean interrupted = false;

   @Override
   public void interrupt(Blackboard board) {
      this.interrupted = true;
      this.onInterrupted(board);
   }

   protected abstract void onInterrupted(Blackboard var1);

   @Override
   public void reset() {
      this.interrupted = false;
      super.reset();
   }
}
