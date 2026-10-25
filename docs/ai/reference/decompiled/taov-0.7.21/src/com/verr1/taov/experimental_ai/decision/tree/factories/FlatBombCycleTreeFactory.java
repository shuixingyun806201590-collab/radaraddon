package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.cycle.flat.SetFlatBombLeadIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;

public final class FlatBombCycleTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "flat_bomb_cycle";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      return AttackCycleTreeFactorySupport.buildCycle(this.typeId(), "else_flat_bomb_run", new SetFlatBombLeadIntentAction(runtime), runtime);
   }
}
