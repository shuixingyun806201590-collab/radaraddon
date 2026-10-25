package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public class Interrupt extends Decorator {
   private final Node condition;
   private boolean wasConditionMet;
   private boolean hasInterrupted;

   public Interrupt(Node condition, Node child) {
      super(child);
      this.condition = condition;
      this.wasConditionMet = false;
   }

   @Override
   public Status execute(Blackboard board) {
      boolean isConditionMet = this.condition.execute(board) == Status.SUCCESS;
      if (this.wasConditionMet && !isConditionMet) {
         if (this.child instanceof Interruptible it) {
            it.interrupt(null);
         }

         this.child.reset();
         this.hasInterrupted = true;
         this.wasConditionMet = false;
         return Status.FAILURE;
      } else {
         this.wasConditionMet = isConditionMet;
         if (this.hasInterrupted) {
            return Status.FAILURE;
         } else if (!isConditionMet) {
            return Status.FAILURE;
         } else {
            Status status = this.child.execute(board);
            if (status != Status.RUNNING) {
               this.reset();
            }

            return status;
         }
      }
   }

   @Override
   public void reset() {
      this.hasInterrupted = false;
      this.wasConditionMet = false;
      this.child.reset();
   }
}
