package com.verr1.taov.unstable.ai.core;

import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.core.nodes.Node;

public class BehaviorTree {
   public static final BehaviorTree EMPTY = new BehaviorTree(new Action() {
      @Override
      protected Status perform(Blackboard blackboard) {
         return Status.SUCCESS;
      }
   });
   private Node root;

   public BehaviorTree(Node root) {
      this.root = root;
   }

   public void update(Blackboard blackboard) {
      this.root.execute(blackboard);
   }
}
