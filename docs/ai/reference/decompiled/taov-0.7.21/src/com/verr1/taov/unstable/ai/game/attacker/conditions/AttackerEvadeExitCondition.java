package com.verr1.taov.unstable.ai.game.attacker.conditions;

import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;

public class AttackerEvadeExitCondition extends Condition {
   @Override
   protected boolean check(Blackboard blackboard) {
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      return awareness == null ? false : awareness.distance() > 3.2 * context.cruiseRadius() && context.fireCooldown() < 100.0;
   }
}
