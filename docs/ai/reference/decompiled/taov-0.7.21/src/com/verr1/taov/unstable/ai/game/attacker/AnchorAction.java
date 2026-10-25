package com.verr1.taov.unstable.ai.game.attacker;

import com.verr1.taov.unstable.ai.api.IAnchorContext;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import java.util.Optional;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AnchorAction extends Action {
   public static final Address<Vector3d> LATEST = new Address<>("latest_target", Vector3d.class);

   @Override
   protected Status perform(Blackboard blackboard) {
      IAnchorContext context = blackboard.get(SharedAIKeys.ANCHOR_CONTEXT);
      if (context == null) {
         return Status.RUNNING;
      } else {
         if (context.noGroundTarget()) {
            Vector3dc latest = (Vector3dc)blackboard.computeIfAbsent(LATEST, () -> provide(context));
            Vector3dc current = context.getPosition();
            if (xzDist(latest, current) > context.cruiseRadius() * 6.0) {
               blackboard.set(LATEST, provide(context));
            }
         } else {
            Vector3dc v = Optional.ofNullable(context.getGroundTarget()).orElseGet(() -> provide(context));
            blackboard.computeIfAbsent(LATEST, () -> provide(context)).set(v);
         }

         return Status.RUNNING;
      }
   }

   private static Vector3d provide(IAnchorContext context) {
      Vector3d v = new Vector3d(context.getPosition());
      v.y = context.height();
      return v;
   }

   private static double xzDist(Vector3dc a, Vector3dc b) {
      return Math.sqrt((a.x() - b.x()) * (a.x() - b.x()) + (a.z() - b.z()) * (a.z() - b.z()));
   }
}
