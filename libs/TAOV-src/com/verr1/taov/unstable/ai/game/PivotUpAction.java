package com.verr1.taov.unstable.ai.game;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.api.IAirController;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class PivotUpAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      ControlCraft.LOGGER.debug("Pivoting up");
      IAirContext context = blackboard.get(SharedAIKeys.AIR_COMMON);
      AirBaseAwareness awareness = blackboard.get(SharedAIKeys.AWARENESS);
      if (context != null && awareness != null) {
         IAirController controller = context.controller();
         double angle = (Math.PI * 2) * awareness.peekRandom(2);
         Vector3dc up = new Vector3d(Math.cos(angle), 5.0, Math.sin(angle));
         controller.overrideTarget(up);
         return Status.RUNNING;
      } else {
         return Status.RUNNING;
      }
   }
}
