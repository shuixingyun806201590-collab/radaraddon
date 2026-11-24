package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.HasThreatTargetCondition;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.MaintainDogfightTargetingScorersAction;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.SetDefensiveBreakIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetFigureEightLoiterIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.ReactiveSequence;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;

public final class DogfightDefenseLoiterTestTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "dogfight_defense_loiter_test";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      MaintainDogfightTargetingScorersAction applyTargeting = new MaintainDogfightTargetingScorersAction(runtime);
      HasThreatTargetCondition enterHasThreat = new HasThreatTargetCondition(runtime);
      HasThreatTargetCondition exitHasThreatProbe = new HasThreatTargetCondition(runtime);
      Inverter exitNoThreat = new Inverter(exitHasThreatProbe);
      SetDefensiveBreakIntentAction defense = new SetDefensiveBreakIntentAction(runtime);
      SetFigureEightLoiterIntentAction loiter = new SetFigureEightLoiterIntentAction(runtime);
      ThenUntilElse threatSwitch = new ThenUntilElse(enterHasThreat, defense, exitNoThreat, loiter);
      ReactiveSequence rootSequence = new ReactiveSequence();
      rootSequence.addChild(new Node[]{applyTargeting, threatSwitch});
      Always root = new Always(rootSequence);
      AirTreeNodeDef threatSwitchDef = AirTreeNodeDef.of(
         "threat_switch",
         threatSwitch,
         AirTreeNodeDef.of("enter_has_threat", enterHasThreat),
         AirTreeNodeDef.of("then_defensive_break", defense),
         AirTreeNodeDef.of("exit_no_threat", exitNoThreat, AirTreeNodeDef.of("exit_has_threat_probe", exitHasThreatProbe)),
         AirTreeNodeDef.of("else_loiter", loiter)
      );
      AirTreeNodeDef rootSequenceDef = AirTreeNodeDef.of(
         "root_sequence", rootSequence, AirTreeNodeDef.of("maintain_dogfight_targeting", applyTargeting), threatSwitchDef
      );
      return new AirTreeDefinition(this.typeId(), AirTreeNodeDef.of("root", root, rootSequenceDef));
   }
}
