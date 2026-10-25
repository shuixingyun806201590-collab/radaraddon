package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public class ThenUntilElse implements Node, Interruptible {
   private final Node thenNode;
   private final Node elseNode;
   private final Node enter;
   private final Node exit;
   private boolean isEntered = false;

   public ThenUntilElse(Node enter, Node thenNode, Node exit, Node elseNode) {
      this.thenNode = thenNode;
      this.elseNode = elseNode;
      this.enter = enter;
      this.exit = exit;
   }

   @Override
   public Status execute(Blackboard board) {
      if (!this.isEntered) {
         if (this.enter.execute(board) == Status.SUCCESS) {
            this.isEntered = true;
            this.interrupt(this.elseNode, board);
         }
      } else if (this.exit.execute(board) == Status.SUCCESS) {
         this.isEntered = false;
         this.interrupt(this.thenNode, board);
      }

      return this.isEntered ? this.executeAndReset(this.thenNode, board) : this.executeAndReset(this.elseNode, board);
   }

   private void interrupt(Node node, Blackboard blackboard) {
      if (node instanceof Interruptible interruptible) {
         interruptible.interrupt(blackboard);
      }

      node.reset();
   }

   private Status executeAndReset(Node node, Blackboard blackboard) {
      Status status = node.execute(blackboard);
      if (status == Status.RUNNING) {
         return Status.RUNNING;
      } else {
         node.reset();
         return status;
      }
   }

   @Override
   public void reset() {
      this.isEntered = false;
      this.thenNode.reset();
      this.elseNode.reset();
   }

   @Override
   public void interrupt(Blackboard board) {
      if (this.isEntered) {
         this.interrupt(this.thenNode, board);
      } else {
         this.interrupt(this.elseNode, board);
      }
   }
}
