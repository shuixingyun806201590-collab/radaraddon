package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.HasAttackTargetCondition;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.BreakoutCompleteCondition;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.EgressCompleteCondition;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetFigureEightLoiterIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetFlatStandOffIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetLocalBreakoutIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.ShouldEnterBreakoutCondition;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.ShouldEnterEgressCondition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;

final class AttackCycleTreeFactorySupport {
   private AttackCycleTreeFactorySupport() {
   }

   static AirTreeDefinition buildCycle(String typeId, String attackNodeId, Node attackNode, AirDecisionRuntime runtime) {
      return buildCycle(typeId, attackNodeId, attackNode, new SetFlatStandOffIntentAction(runtime), runtime);
   }

   static AirTreeDefinition buildCycle(String typeId, String attackNodeId, Node attackNode, Node egressNode, AirDecisionRuntime runtime) {
      HasAttackTargetCondition enterHasTarget = new HasAttackTargetCondition(runtime);
      HasAttackTargetCondition exitHasTargetProbe = new HasAttackTargetCondition(runtime);
      Inverter exitNoTarget = new Inverter(exitHasTargetProbe);
      ShouldEnterEgressCondition enterEgress = new ShouldEnterEgressCondition(runtime);
      EgressCompleteCondition exitEgressComplete = new EgressCompleteCondition(runtime);
      ShouldEnterBreakoutCondition enterBreakout = new ShouldEnterBreakoutCondition(runtime);
      BreakoutCompleteCondition exitBreakoutComplete = new BreakoutCompleteCondition(runtime);
      SetFigureEightLoiterIntentAction loiter = new SetFigureEightLoiterIntentAction(runtime);
      SetLocalBreakoutIntentAction breakout = new SetLocalBreakoutIntentAction(runtime);
      ThenUntilElse egressSwitch = new ThenUntilElse(enterEgress, egressNode, exitEgressComplete, attackNode);
      ThenUntilElse targetSwitch = new ThenUntilElse(enterHasTarget, egressSwitch, exitNoTarget, loiter);
      ThenUntilElse breakoutSwitch = new ThenUntilElse(enterBreakout, breakout, exitBreakoutComplete, targetSwitch);
      Always root = new Always(breakoutSwitch);
      AirTreeNodeDef egressSwitchDef = AirTreeNodeDef.of(
         "attack_cycle_switch",
         egressSwitch,
         AirTreeNodeDef.of("enter_egress", enterEgress),
         AirTreeNodeDef.of("then_egress", egressNode),
         AirTreeNodeDef.of("exit_egress_complete", exitEgressComplete),
         AirTreeNodeDef.of(attackNodeId, attackNode)
      );
      AirTreeNodeDef targetSwitchDef = AirTreeNodeDef.of(
         "target_switch",
         targetSwitch,
         AirTreeNodeDef.of("enter_has_target", enterHasTarget),
         egressSwitchDef,
         AirTreeNodeDef.of("exit_no_target", exitNoTarget, AirTreeNodeDef.of("exit_has_target_probe", exitHasTargetProbe)),
         AirTreeNodeDef.of("else_loiter", loiter)
      );
      AirTreeNodeDef breakoutSwitchDef = AirTreeNodeDef.of(
         "breakout_switch",
         breakoutSwitch,
         AirTreeNodeDef.of("enter_breakout", enterBreakout),
         AirTreeNodeDef.of("then_breakout", breakout),
         AirTreeNodeDef.of("exit_breakout_complete", exitBreakoutComplete),
         targetSwitchDef
      );
      AirTreeNodeDef rootDef = AirTreeNodeDef.of("root", root, breakoutSwitchDef);
      return new AirTreeDefinition(typeId, rootDef);
   }
}
