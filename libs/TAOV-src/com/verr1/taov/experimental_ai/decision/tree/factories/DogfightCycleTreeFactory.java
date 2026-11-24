package com.verr1.taov.experimental_ai.decision.tree.factories;

import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.nodes.HasAttackTargetCondition;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightAttackCompleteCondition;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightDefenseCompleteCondition;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.MaintainDogfightTargetingScorersAction;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.SetDefensiveBreakIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.SetDogfightAttackIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.SetDogfightRepositionIntentAction;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.ShouldEnterDogfightAttackCondition;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.ShouldEnterDogfightDefenseCondition;
import com.verr1.taov.experimental_ai.decision.nodes.standoff.SetFigureEightLoiterIntentAction;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeNodeDef;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.ReactiveSequence;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;

public final class DogfightCycleTreeFactory implements AirBehaviorTreeFactory {
   @Override
   public String typeId() {
      return "dogfight_cycle";
   }

   @Override
   public AirTreeDefinition build(AirDecisionRuntime runtime) {
      MaintainDogfightTargetingScorersAction applyTargeting = new MaintainDogfightTargetingScorersAction(runtime);
      ShouldEnterDogfightDefenseCondition enterDefense = new ShouldEnterDogfightDefenseCondition(runtime);
      DogfightDefenseCompleteCondition exitDefense = new DogfightDefenseCompleteCondition(runtime);
      SetDefensiveBreakIntentAction defense = new SetDefensiveBreakIntentAction(runtime);
      HasAttackTargetCondition enterHasTarget = new HasAttackTargetCondition(runtime);
      HasAttackTargetCondition exitHasTargetProbe = new HasAttackTargetCondition(runtime);
      Inverter exitNoTarget = new Inverter(exitHasTargetProbe);
      ShouldEnterDogfightAttackCondition enterAttack = new ShouldEnterDogfightAttackCondition(runtime);
      DogfightAttackCompleteCondition exitAttack = new DogfightAttackCompleteCondition(runtime);
      SetDogfightAttackIntentAction attack = new SetDogfightAttackIntentAction(runtime);
      SetDogfightRepositionIntentAction reposition = new SetDogfightRepositionIntentAction(runtime);
      SetFigureEightLoiterIntentAction loiter = new SetFigureEightLoiterIntentAction(runtime);
      ThenUntilElse attackSwitch = new ThenUntilElse(enterAttack, attack, exitAttack, reposition);
      ThenUntilElse targetSwitch = new ThenUntilElse(enterHasTarget, attackSwitch, exitNoTarget, loiter);
      ThenUntilElse defenseSwitch = new ThenUntilElse(enterDefense, defense, exitDefense, targetSwitch);
      ReactiveSequence rootSequence = new ReactiveSequence();
      rootSequence.addChild(new Node[]{applyTargeting, defenseSwitch});
      Always root = new Always(rootSequence);
      AirTreeNodeDef attackSwitchDef = AirTreeNodeDef.of(
         "attack_switch",
         attackSwitch,
         AirTreeNodeDef.of("enter_attack", enterAttack),
         AirTreeNodeDef.of("then_dogfight_attack", attack),
         AirTreeNodeDef.of("exit_attack", exitAttack),
         AirTreeNodeDef.of("else_dogfight_reposition", reposition)
      );
      AirTreeNodeDef targetSwitchDef = AirTreeNodeDef.of(
         "target_switch",
         targetSwitch,
         AirTreeNodeDef.of("enter_has_target", enterHasTarget),
         attackSwitchDef,
         AirTreeNodeDef.of("exit_no_target", exitNoTarget, AirTreeNodeDef.of("exit_has_target_probe", exitHasTargetProbe)),
         AirTreeNodeDef.of("else_loiter", loiter)
      );
      AirTreeNodeDef defenseSwitchDef = AirTreeNodeDef.of(
         "defense_switch",
         defenseSwitch,
         AirTreeNodeDef.of("enter_defense", enterDefense),
         AirTreeNodeDef.of("then_dogfight_defense", defense),
         AirTreeNodeDef.of("exit_defense", exitDefense),
         targetSwitchDef
      );
      AirTreeNodeDef rootSequenceDef = AirTreeNodeDef.of(
         "root_sequence", rootSequence, AirTreeNodeDef.of("maintain_dogfight_targeting", applyTargeting), defenseSwitchDef
      );
      return new AirTreeDefinition(this.typeId(), AirTreeNodeDef.of("root", root, rootSequenceDef));
   }
}
