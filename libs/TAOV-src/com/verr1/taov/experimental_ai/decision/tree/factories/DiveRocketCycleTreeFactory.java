package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.cycle.dive.SetDiveRocketIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;

public final class DiveRocketCycleTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "dive_rocket_cycle";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      return AttackCycleTreeFactorySupport.buildCycle(this.typeId(), "else_dive_rocket_run", new SetDiveRocketIntentAction(runtime), runtime);
   }
}
