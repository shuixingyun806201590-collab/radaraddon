package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;

public class NavalReverseAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalReverseAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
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
      boolean reverse = !blackboard.computeIfAbsent(NavalAddresses.REVERSE, () -> false);
      blackboard.set(NavalAddresses.SPEED, max_v);
      blackboard.set(NavalAddresses.REVERSE, reverse);
      return Status.SUCCESS;
   }
}
