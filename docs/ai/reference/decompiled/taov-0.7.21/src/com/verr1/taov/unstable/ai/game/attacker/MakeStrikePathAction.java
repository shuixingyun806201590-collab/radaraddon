package com.verr1.taov.unstable.ai.game.attacker;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.blocks.attacker.AiAttackerBlockEntity;
import com.verr1.taov.unstable.pathing.dubins.DubinsCalculator;
import com.verr1.taov.unstable.pathing.path.IPath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class MakeStrikePathAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      if (context == null) {
         return Status.RUNNING;
      } else {
         Vector3dc pos = context.getPosition();
         Vector3dc vel = context.getHeading();
         Vector3dc t_pos = context.getGroundTarget();
         if (t_pos == null) {
            return Status.SUCCESS;
         } else {
            double enterYaw = blackboard.computeIfAbsent(MakeAdjustPathAction.ENTER_YAW, () -> Math.random() * 2.0 * Math.PI);
            double enterPitch = blackboard.computeIfAbsent(MakeAdjustPathAction.ENTER_YAW, () -> Math.toRadians(MathUtils.lerp(Math.random(), 30.0, 60.0)));
            Vector3dc strikeDirection = new Vector3d(Math.cos(enterYaw), Math.tan(enterPitch), Math.sin(enterYaw)).normalize();
            IPath adjust0 = DubinsCalculator.dubinsMatchEnd(
               pos, MathUtils.safeNormalize(vel, new Vector3d(0.0, 1.0, 0.0)), t_pos, strikeDirection.negate(new Vector3d()), context.cruiseRadius()
            );
            if (adjust0 == null) {
               return Status.FAILURE;
            } else {
               blackboard.set(PathAlongAction.LATEST_ACCUMULATED, 0.0);
               blackboard.set(AiAttackerBlockEntity.CURRENT_CRUISE, adjust0);
               return Status.SUCCESS;
            }
         }
      }
   }
}
