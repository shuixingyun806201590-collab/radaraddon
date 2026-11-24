package com.verr1.taov.experimental.decide.tree.factories;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.nodes.AltitudeBelowCondition;
import com.verr1.taov.experimental.decide.nodes.ClimbAction;
import com.verr1.taov.experimental.decide.nodes.CruiseAction;
import com.verr1.taov.experimental.decide.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental.decide.tree.AirTreeDefinition;
import com.verr1.taov.experimental.decide.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;

public class BasicAltitudeGuardTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "basic_altitude_guard";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      AltitudeBelowCondition enterBelow = new AltitudeBelowCondition(runtime);
      AltitudeBelowCondition exitProbeBelow = new AltitudeBelowCondition(runtime);
      Inverter exitNotBelow = new Inverter(exitProbeBelow);
      ClimbAction climb = new ClimbAction(runtime);
      CruiseAction cruise = new CruiseAction(runtime);
      ThenUntilElse switchMode = new ThenUntilElse(enterBelow, climb, exitNotBelow, cruise);
      Always root = new Always(switchMode);
      AirTreeNodeDef rootDef = AirTreeNodeDef.of(
         "root",
         root,
         AirTreeNodeDef.of(
            "altitude_guard",
            switchMode,
            AirTreeNodeDef.of("enter_below", enterBelow),
            AirTreeNodeDef.of("then_climb", climb),
            AirTreeNodeDef.of("exit_not_below", exitNotBelow, AirTreeNodeDef.of("exit_probe_below", exitProbeBelow)),
            AirTreeNodeDef.of("else_cruise", cruise)
         )
      );
      return new AirTreeDefinition(this.typeId(), rootDef);
   }
}
