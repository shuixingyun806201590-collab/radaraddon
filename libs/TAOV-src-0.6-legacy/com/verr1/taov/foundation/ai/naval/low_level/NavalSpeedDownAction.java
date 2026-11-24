package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;

public class NavalSpeedDownAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalSpeedDownAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      double v = blackboard.computeIfAbsent(NavalAddresses.SPEED, () -> 1.0);
      double w = this.control.targetRudder();
      double max_v = this.params.cruiseMaxVelocity();
      double max_w = this.params.cruiseMaxAngularVelocity();
      double min_v = max_v * 0.3;
      if (Math.abs(v) > min_v) {
         double new_v = MathUtils.lerp(0.9, 0.0, v);
         blackboard.set(NavalAddresses.SPEED, new_v);
         return Status.SUCCESS;
      } else {
         return Status.FAILURE;
      }
   }
}
