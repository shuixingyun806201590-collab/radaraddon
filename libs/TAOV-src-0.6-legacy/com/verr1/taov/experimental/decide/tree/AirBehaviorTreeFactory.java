package com.verr1.taov.experimental.decide.tree;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;

public interface AirBehaviorTreeFactory {
   String typeId();

   AirTreeDefinition build(AirDecisionRuntime var1);
}
