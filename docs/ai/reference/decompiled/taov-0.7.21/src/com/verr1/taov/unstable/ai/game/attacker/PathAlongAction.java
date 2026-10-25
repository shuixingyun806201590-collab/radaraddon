package com.verr1.taov.unstable.ai.game.attacker;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.taov.unstable.ai.api.IAirController;
import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.core.nodes.Interruptible;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.blocks.attacker.AiAttackerBlockEntity;
import com.verr1.taov.unstable.pathing.path.IPath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class PathAlongAction extends Action implements Interruptible {
   public static Address<Double> LATEST_ACCUMULATED = new Address<>("latest_acc", Double.class);

   @Override
   protected Status perform(Blackboard blackboard) {
      ControlCraft.LOGGER.debug("pathing along");
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      IPath current = blackboard.get(AiAttackerBlockEntity.CURRENT_CRUISE);
      if (context == null) {
         return Status.FAILURE;
      } else if (current == null) {
         return Status.FAILURE;
      } else {
         IAirController controller = context.controller();
         Vector3dc pos = context.getPosition();
         double distance = current.closestDistanceFromStart(pos);
         double vel = context.cruiseVelocity();
         double latestAccumulated = blackboard.computeIfAbsent(LATEST_ACCUMULATED, () -> 0.0);
         double acc = distance + vel * 0.8;
         blackboard.set(LATEST_ACCUMULATED, acc);
         Vector3dc lookAhead = current.point(acc);
         controller.overrideTarget(lookAhead.sub(pos, new Vector3d()));
         unsafeRenderPosition(lookAhead, this);
         Vector3dc close = current.point(distance);
         if (close.distance(pos) > context.extremeRadius() * 2.0) {
            ControlCraft.LOGGER.info("off path {}", this);
            return Status.FAILURE;
         } else if (Math.abs(distance - current.length()) < 6.0) {
            ControlCraft.LOGGER.info("path done {}", this);
            return Status.SUCCESS;
         } else {
            return Status.RUNNING;
         }
      }
   }

   public static void unsafeRenderPosition(Vector3dc lookAhead, Object token) {
   }

   @Override
   public void interrupt(Blackboard blackboard) {
      IAttackerContext context = blackboard.get(SharedAIKeys.ATTACKER_CONTEXT);
      context.fireAt(context.getHeading());
   }
}
