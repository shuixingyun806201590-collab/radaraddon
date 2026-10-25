package com.verr1.taov.unstable.ai.game.cruiser;

import com.verr1.taov.unstable.ai.api.IFighterJetContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import java.util.Optional;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class FighterAwarenessAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      IFighterJetContext context = blackboard.get(SharedAIKeys.FIGHTER_CONTEXT);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context != null && awareness != null) {
         Vector3dc currentP = context.getPosition();
         Vector3dc currentV = context.getVelocity();
         awareness.overrideDual(currentP, currentV);
         awareness.tick();
         Vector3dc targetPNullable = context.getTargetPosition();
         Vector3dc targetV = Optional.ofNullable(context.getTargetVelocity()).orElse(new Vector3d());
         if (targetPNullable == null) {
            return Status.RUNNING;
         } else {
            Vector3dc fireP = currentP.fma(10.0, context.getHeading(), new Vector3d());
            Vector3dc aim = AIControlUtils.aimPredict(targetPNullable, targetV, fireP, 180.0);
            Vector3dc finalTarget = aim == null ? targetPNullable : aim;
            awareness.overrideTarget(finalTarget, targetV, context.getTargetPosition(), context.getHeading());
            return Status.RUNNING;
         }
      } else {
         return Status.RUNNING;
      }
   }
}
