package com.verr1.taov.unstable.ai.game.attacker.conditions;

import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;

public class AttackEnterCondition extends Condition {
   @Override
   protected boolean check(Blackboard blackboard) {
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      return context == null ? false : !context.noGroundTarget();
   }
}
