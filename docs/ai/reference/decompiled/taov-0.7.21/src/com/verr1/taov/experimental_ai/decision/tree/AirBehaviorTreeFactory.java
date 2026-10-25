package com.verr1.taov.experimental_ai.decision.tree;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;

public interface AirBehaviorTreeFactory {
   String typeId();

   AirTreeDefinition build(AirDecisionRuntime var1);
}
