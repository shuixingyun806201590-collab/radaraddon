package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.cycle.flat.SetFlatRocketIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;

public final class FlatRocketCycleTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "flat_rocket_cycle";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      return AttackCycleTreeFactorySupport.buildCycle(this.typeId(), "else_flat_rocket_run", new SetFlatRocketIntentAction(runtime), runtime);
   }
}
