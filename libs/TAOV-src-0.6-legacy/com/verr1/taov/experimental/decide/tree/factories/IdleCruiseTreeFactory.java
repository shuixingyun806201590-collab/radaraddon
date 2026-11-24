package com.verr1.taov.experimental.decide.tree.factories;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.nodes.CruiseAction;
import com.verr1.taov.experimental.decide.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental.decide.tree.AirTreeDefinition;
import com.verr1.taov.experimental.decide.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Always;

public class IdleCruiseTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "idle_cruise";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      CruiseAction cruise = new CruiseAction(runtime);
      Always root = new Always(cruise);
      AirTreeNodeDef rootDef = AirTreeNodeDef.of("root", root, AirTreeNodeDef.of("cruise", cruise));
      return new AirTreeDefinition(this.typeId(), rootDef);
   }
}
