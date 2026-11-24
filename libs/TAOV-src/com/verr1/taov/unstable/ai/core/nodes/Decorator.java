package com.verr1.taov.unstable.ai.core.nodes;

public abstract class Decorator implements Node {
   protected final Node child;

   public Decorator(Node child) {
      this.child = child;
   }

   @Override
   public void reset() {
      this.child.reset();
   }
}
