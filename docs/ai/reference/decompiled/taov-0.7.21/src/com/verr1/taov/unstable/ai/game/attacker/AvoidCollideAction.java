package com.verr1.taov.unstable.ai.game.attacker;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AvoidCollideAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      String msg = "Avoiding collision--";
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context == null) {
         return Status.FAILURE;
      } else {
         Quaterniondc q = context.getRotation();
         Vector3d aim = new Vector3d();
         double angle = (Math.PI * 2) * awareness.peekRandom(2);
         Vector3dc head = MathUtils.safeNormalize(new Vector3d(context.getHeading()).setComponent(1, 0.0), new Vector3d(1.0, 0.0, 0.0));
         if (awareness.currentHeight() > context.cruiseRadius() * 1.5) {
            if (awareness.currentObstacleDistance() / context.cruiseVelocity() > 2.0) {
               return Status.SUCCESS;
            }

            msg = msg + "pull-away:";
            aim.set(q.transform(new Vector3d(Math.cos(angle), Math.sin(angle), -5.0)));
         } else {
            msg = msg + "pull-up:";
            aim.set(new Vector3d(head.x() * 3.0, 15.0, head.z() * 3.0));
         }

         context.controller().overrideTarget(aim);
         return Status.RUNNING;
      }
   }
}
