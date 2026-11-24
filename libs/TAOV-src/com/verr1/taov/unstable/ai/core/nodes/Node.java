package com.verr1.taov.unstable.ai.core.nodes;

import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;

public interface Node {
   Status execute(Blackboard var1);

   default void reset() {
   }
}
