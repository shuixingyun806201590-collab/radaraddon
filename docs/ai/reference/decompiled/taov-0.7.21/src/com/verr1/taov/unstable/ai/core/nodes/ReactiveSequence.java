package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public class ReactiveSequence extends CompositeNode implements Interruptible {
   @Override
   public Status execute(Blackboard blackboard) {
      int previousRunningIndex = this.lastStatus == Status.RUNNING ? this.currentChildIndex : -1;

      for (int i = 0; i < this.children.size(); i++) {
         Status status = this.children.get(i).execute(blackboard);
         switch (status) {
            case SUCCESS:
            default:
            case FAILURE:
               this.interruptPrevious(previousRunningIndex, i, blackboard);
               this.reset();
               return Status.FAILURE;
            case RUNNING:
               this.interruptPrevious(previousRunningIndex, i, blackboard);
               this.currentChildIndex = i;
               this.lastStatus = Status.RUNNING;
               return Status.RUNNING;
         }
      }

      this.interruptPrevious(previousRunningIndex, -1, blackboard);
      this.reset();
      return Status.SUCCESS;
   }

   private void interruptPrevious(int previousRunningIndex, int currentIndex, Blackboard blackboard) {
      if (previousRunningIndex >= 0 && previousRunningIndex != currentIndex && previousRunningIndex < this.children.size()) {
         Node previous = this.children.get(previousRunningIndex);
         if (previous instanceof Interruptible interruptible) {
            interruptible.interrupt(blackboard);
         }

         previous.reset();
      }
   }

   @Override
   public void interrupt(Blackboard board) {
      if (this.lastStatus == Status.RUNNING && this.currentChildIndex < this.children.size()) {
         Node current = this.children.get(this.currentChildIndex);
         if (current instanceof Interruptible interruptible) {
            interruptible.interrupt(board);
         }
      }

      this.reset();
   }
}
