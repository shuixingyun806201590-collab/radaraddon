package com.verr1.taov.experimental_ai.decision.tree;

import com.verr1.taov.unstable.ai.core.nodes.Node;
import java.util.Arrays;
import java.util.List;

public record AirTreeNodeDef(String id, Node node, List<AirTreeNodeDef> children) {
   public AirTreeNodeDef(String id, Node node, List<AirTreeNodeDef> children) {
      children = List.copyOf(children);
      this.id = id;
      this.node = node;
      this.children = children;
   }

   public static AirTreeNodeDef of(String id, Node node, AirTreeNodeDef... children) {
      return new AirTreeNodeDef(id, node, Arrays.asList(children));
   }
}
