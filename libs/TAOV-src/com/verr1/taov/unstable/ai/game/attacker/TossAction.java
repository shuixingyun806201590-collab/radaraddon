package com.verr1.taov.unstable.ai.game.attacker;

import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class TossAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      if (context == null) {
         return Status.FAILURE;
      } else {
         Vector3dc dir = context.getGroundTarget().sub(context.getPosition(), new Vector3d());
         double angle = context.getHeading().angle(dir);
         context.fireAt(angle < context.shootTolerance() ? dir : context.getHeading());
         return Status.SUCCESS;
      }
   }
}
