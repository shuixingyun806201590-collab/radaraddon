package com.verr1.taov.unstable.ai.game;

import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.api.IAirController;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class PivotToAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      IAirContext context = blackboard.get(SharedAIKeys.AIR_COMMON);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context != null && awareness != null) {
         IAirController controller = context.controller();
         Vector3dc op_wc = awareness.targetPosition().sub(awareness.currentPosition(), new Vector3d());
         controller.overrideTarget(op_wc);
         return Status.RUNNING;
      } else {
         return Status.RUNNING;
      }
   }
}
