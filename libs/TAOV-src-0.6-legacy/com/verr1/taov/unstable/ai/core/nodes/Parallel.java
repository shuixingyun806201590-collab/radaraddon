package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public class Parallel extends CompositeNode {
   private final ParallelPolicy policy;
   private Status[] childStatuses;

   public Parallel(ParallelPolicy policy) {
      this.policy = policy;
   }

   @Override
   public Status execute(Blackboard board) {
      if (this.childStatuses == null || this.childStatuses.length != this.children.size()) {
         this.childStatuses = new Status[this.children.size()];

         for (int i = 0; i < this.children.size(); i++) {
            this.childStatuses[i] = Status.RUNNING;
         }
      }

      boolean anyRunning = false;
      int successCount = 0;
      int failureCount = 0;

      for (int i = 0; i < this.children.size(); i++) {
         if (this.childStatuses[i] == Status.RUNNING) {
            this.childStatuses[i] = this.children.get(i).execute(board);
         }

         if (this.childStatuses[i] == Status.RUNNING) {
            anyRunning = true;
         } else if (this.childStatuses[i] == Status.SUCCESS) {
            successCount++;
         } else if (this.childStatuses[i] == Status.FAILURE) {
            failureCount++;
         }
      }

      if (anyRunning) {
         return Status.RUNNING;
      } else {
         return switch (this.policy) {
            case SUCCEED_ON_ALL -> successCount == this.children.size() ? Status.SUCCESS : Status.FAILURE;
            case SUCCEED_ON_ONE -> successCount > 0 ? Status.SUCCESS : Status.FAILURE;
            case SUCCEED_ON_MAJORITY -> successCount > failureCount ? Status.SUCCESS : Status.FAILURE;
         };
      }
   }

   @Override
   public void reset() {
      for (Node child : this.children) {
         child.reset();
      }

      this.childStatuses = null;
   }
}
