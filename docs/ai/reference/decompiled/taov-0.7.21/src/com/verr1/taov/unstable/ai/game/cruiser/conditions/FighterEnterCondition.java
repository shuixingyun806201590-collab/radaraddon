package com.verr1.taov.unstable.ai.game.cruiser.conditions;

import com.verr1.taov.unstable.ai.api.IFighterJetContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;

public class FighterEnterCondition extends Condition {
   @Override
   protected boolean check(Blackboard blackboard) {
      IFighterJetContext context = blackboard.get(SharedAIKeys.FIGHTER_CONTEXT);
      return context == null ? false : !context.noTarget();
   }
}
