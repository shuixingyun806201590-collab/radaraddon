package com.verr1.taov.unstable.ai.game.cruiser.conditions;

import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;

public class EvadeEnterCondition extends Condition {
   @Override
   protected boolean check(Blackboard blackboard) {
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      IAirContext context = blackboard.get(SharedAIKeys.AIR_COMMON);
      return awareness == null ? false : awareness.isInLossCone(2.5 * context.cruiseVelocity()) || awareness.closingRate() < 1.0;
   }
}
