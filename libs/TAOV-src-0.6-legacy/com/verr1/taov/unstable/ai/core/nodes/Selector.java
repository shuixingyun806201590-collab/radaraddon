package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public class Selector extends CompositeNode implements Interruptible {
   @Override
   public Status execute(Blackboard blackboard) {
      while (this.currentChildIndex < this.children.size()) {
         Status status = this.children.get(this.currentChildIndex).execute(blackboard);
         switch (status) {
            case SUCCESS:
               this.reset();
               return Status.FAILURE;
            case FAILURE:
            default:
               this.currentChildIndex++;
               break;
            case RUNNING:
               this.lastStatus = Status.RUNNING;
               return Status.RUNNING;
         }
      }

      this.reset();
      return Status.FAILURE;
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
