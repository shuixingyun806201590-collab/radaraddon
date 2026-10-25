package com.verr1.taov.experimental_ai.decision.tree;

import com.verr1.taov.unstable.ai.core.nodes.Node;

public record AirTreeDefinition(String typeId, AirTreeNodeDef root) {
   public Node rootNode() {
      return this.root.node();
   }
}
