package com.verr1.taov.unstable.ai.game;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.api.IAirController;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.core.nodes.Interruptible;
import com.verr1.taov.unstable.ai.game.attacker.PathAlongAction;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class PivotAwayAction extends Action implements Interruptible {
   @Override
   protected Status perform(Blackboard blackboard) {
      IAirContext context = blackboard.get(SharedAIKeys.AIR_COMMON);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context != null && awareness != null) {
         IAirController controller = context.controller();
         ControlCraft.LOGGER.debug("pivoting away from deploy");
         Vector3dc targetP = awareness.targetPosition();
         Vector3dc targetV = awareness.targetVelocity();
         Vector3dc currentP = context.getPosition();
         Vector3dc currentV = context.getVelocity();
         double safeDistance = awareness.safeDistance();
         double randAn = awareness.peekRandom(4);
         double randSi = awareness.peekRandom(1);
         double evadeAngle = blackboard.computeIfAbsent(SharedAIKeys.EVADE_TARGET_ANGLE, () -> 0.0);
         double evadeOmega = MathUtils.lerp(randAn, 5.0, 8.0) * randSi > 0.5 ? 1.0 : -1.0;
         double evadeAngle_J = randAn * Math.PI * 2.0;
         blackboard.set(SharedAIKeys.EVADE_TARGET_ANGLE, MathUtils.radianReset(evadeAngle + evadeOmega * 0.05));
         Vector3dc back = MathUtils.safeNormalize(targetV.negate(new Vector3d()), new Vector3d(0.0, 1.0, 0.0));
         Vector3dc tang = MathUtils.safeNormalize(back.cross(new Vector3d(0.0, 1.0, 0.0), new Vector3d()), new Vector3d(1.0, 0.0, 0.0));
         Vector3dc evadeTarget_0 = targetP.fma(safeDistance * 3.0, back, new Vector3d());
         Vector3dc evadeTarget_1 = tang.mul(4.0 * safeDistance, new Vector3d()).rotateAxis(evadeAngle, back.x(), back.y(), back.z(), new Vector3d());
         Vector3dc finalTarget = evadeTarget_1.add(evadeTarget_0, new Vector3d());
         Vector3dc finalDirection = finalTarget.sub(currentP, new Vector3d());
         controller.overrideTarget(finalDirection);
         PathAlongAction.unsafeRenderPosition(finalTarget, this);
         return Status.RUNNING;
      } else {
         return Status.FAILURE;
      }
   }

   @Override
   public void interrupt(Blackboard blackboard) {
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (awareness != null) {
         ;
      }
   }
}
