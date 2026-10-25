package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.pursuit.SetFlatBallisticPursuitIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetRearStandOffIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;

public final class FlatBallisticPursuitCycleTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "flat_ballistic_pursuit_cycle";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      return AttackCycleTreeFactorySupport.buildCycle(
         this.typeId(), "else_flat_ballistic_pursuit", new SetFlatBallisticPursuitIntentAction(runtime), new SetRearStandOffIntentAction(runtime), runtime
      );
   }
}
