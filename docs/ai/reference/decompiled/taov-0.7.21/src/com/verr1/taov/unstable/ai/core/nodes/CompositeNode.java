package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Status;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public abstract class CompositeNode implements Node {
   protected final List<Node> children = new ArrayList<>();
   protected Status lastStatus = Status.FAILURE;
   protected int currentChildIndex = 0;

   public CompositeNode addChild(Node child) {
      this.children.add(child);
      return this;
   }

   public CompositeNode addChild(Node... node) {
      this.children.addAll(Arrays.asList(node));
      return this;
   }

   @Override
   public void reset() {
      this.currentChildIndex = 0;
      this.lastStatus = Status.FAILURE;
      this.children.forEach(Node::reset);
   }
}
