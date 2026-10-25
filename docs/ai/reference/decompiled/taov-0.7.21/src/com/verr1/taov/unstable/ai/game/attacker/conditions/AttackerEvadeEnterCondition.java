package com.verr1.taov.unstable.ai.game.attacker.conditions;

import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;

public class AttackerEvadeEnterCondition extends Condition {
   @Override
   protected boolean check(Blackboard blackboard) {
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      return awareness == null
         ? false
         : awareness.isInLossCone(2.0 * context.cruiseRadius()) || awareness.closingRate() < 2.0 || context.fireCooldown() > 100.0;
   }
}
