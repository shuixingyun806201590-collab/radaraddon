package com.verr1.taov.unstable.ai.game.cruiser;

import com.verr1.taov.unstable.ai.api.IFighterJetContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class FireAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      IFighterJetContext context = blackboard.get(SharedAIKeys.FIGHTER_CONTEXT);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context == null || awareness == null) {
         return Status.RUNNING;
      } else if (context.noTarget()) {
         return Status.RUNNING;
      } else {
         double tol = context.shootTolerance();
         double angle_f = awareness.frontAngle();
         Vector3dc dir = awareness.targetPosition().sub(awareness.currentPosition(), new Vector3d());
         if (dir.length() > 1.0 && angle_f < Math.toRadians(tol)) {
            context.fireAt(dir);
         }

         return Status.RUNNING;
      }
   }
}
