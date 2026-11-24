package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.HasAttackTargetCondition;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.MaintainDogfightTargetingScorersAction;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.SetDogfightRepositionIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetFigureEightLoiterIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.ReactiveSequence;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;

public final class DogfightRepositionLoiterTestTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "dogfight_reposition_loiter_test";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      MaintainDogfightTargetingScorersAction applyTargeting = new MaintainDogfightTargetingScorersAction(runtime);
      HasAttackTargetCondition enterHasTarget = new HasAttackTargetCondition(runtime);
      HasAttackTargetCondition exitHasTargetProbe = new HasAttackTargetCondition(runtime);
      Inverter exitNoTarget = new Inverter(exitHasTargetProbe);
      SetDogfightRepositionIntentAction reposition = new SetDogfightRepositionIntentAction(runtime);
      SetFigureEightLoiterIntentAction loiter = new SetFigureEightLoiterIntentAction(runtime);
      ThenUntilElse targetSwitch = new ThenUntilElse(enterHasTarget, reposition, exitNoTarget, loiter);
      ReactiveSequence rootSequence = new ReactiveSequence();
      rootSequence.addChild(new Node[]{applyTargeting, targetSwitch});
      Always root = new Always(rootSequence);
      AirTreeNodeDef targetSwitchDef = AirTreeNodeDef.of(
         "target_switch",
         targetSwitch,
         AirTreeNodeDef.of("enter_has_target", enterHasTarget),
         AirTreeNodeDef.of("then_dogfight_reposition", reposition),
         AirTreeNodeDef.of("exit_no_target", exitNoTarget, AirTreeNodeDef.of("exit_has_target_probe", exitHasTargetProbe)),
         AirTreeNodeDef.of("else_loiter", loiter)
      );
      AirTreeNodeDef rootSequenceDef = AirTreeNodeDef.of(
         "root_sequence", rootSequence, AirTreeNodeDef.of("maintain_dogfight_targeting", applyTargeting), targetSwitchDef
      );
      return new AirTreeDefinition(this.typeId(), AirTreeNodeDef.of("root", root, rootSequenceDef));
   }
}
