package com.verr1.taov.unstable.ai.game.cruiser;

import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;

public class SuicideAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      IAirContext context = blackboard.get(SharedAIKeys.AIR_COMMON);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context != null && awareness != null) {
         if (awareness.shouldDiscard()) {
            context.kill();
         }

         return Status.RUNNING;
      } else {
         return Status.RUNNING;
      }
   }
}
