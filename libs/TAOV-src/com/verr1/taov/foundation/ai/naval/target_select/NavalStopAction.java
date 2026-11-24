package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Vector3d;

public class NavalStopAction extends Action {
   @Override
   protected Status perform(Blackboard blackboard) {
      blackboard.set(NavalAddresses.AIM, new Vector3d());
      blackboard.set(NavalAddresses.SPEED, 0.0);
      return Status.SUCCESS;
   }
}
