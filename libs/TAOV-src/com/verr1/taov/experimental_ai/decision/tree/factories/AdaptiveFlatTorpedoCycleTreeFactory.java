package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.cycle.flat.SetAdaptiveFlatTorpedoIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;

public final class AdaptiveFlatTorpedoCycleTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "adaptive_flat_torpedo_cycle";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      return AttackCycleTreeFactorySupport.buildCycle(this.typeId(), "else_adaptive_flat_torpedo_run", new SetAdaptiveFlatTorpedoIntentAction(runtime), runtime);
   }
}
