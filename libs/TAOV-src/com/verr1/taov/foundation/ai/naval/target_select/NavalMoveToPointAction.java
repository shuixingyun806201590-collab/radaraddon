package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalMoveToPointAction extends Action {
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalMoveToPointAction(INavalAwareness awareness, INavalParams params) {
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      Vector3d center = blackboard.get(NavalAddresses.PATROL_CENTER);
      if (center == null) {
         blackboard.set(NavalAddresses.AIM, new Vector3d());
         blackboard.set(NavalAddresses.SPEED, 0.0);
         return Status.SUCCESS;
      } else {
         Vector3dc ps = this.awareness.currentPosition();
         Vector3dc rel = new Vector3d(center).setComponent(1, ps.y()).sub(ps).setComponent(1, 0.0);
         double arriveRadius = Math.max(30.0, this.params.cruiseMaxVelocity() / this.params.cruiseMaxAngularVelocity());
         if (rel.length() < arriveRadius) {
            TaovMod.LOGGER.debug("move_to_point: arrived, switching to STOP");
            blackboard.set(NavalAddresses.TARGETING, AITargetingTypes.STOP);
            blackboard.set(NavalAddresses.AIM, new Vector3d());
            blackboard.set(NavalAddresses.SPEED, 0.0);
            return Status.SUCCESS;
         } else {
            blackboard.set(NavalAddresses.AIM, new Vector3d(rel));
            return Status.SUCCESS;
         }
      }
   }
}
