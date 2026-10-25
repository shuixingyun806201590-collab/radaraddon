package com.verr1.taov.unstable.ai.game.cruiser.conditions;

import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;

public class FighterPullExitCondition extends Condition {
   @Override
   protected boolean check(Blackboard blackboard) {
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      IAirContext context = blackboard.get(SharedAIKeys.AIR_COMMON);
      if (awareness == null) {
         return false;
      } else {
         double height = awareness.currentHeight();
         double obstacle = awareness.currentObstacleDistance();
         double collideT0 = obstacle / context.cruiseVelocity();
         return height > 2.0 * context.extremeRadius() && collideT0 > 2.0;
      }
   }
}
