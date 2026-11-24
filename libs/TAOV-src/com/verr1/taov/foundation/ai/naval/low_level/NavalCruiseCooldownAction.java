package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;

public class NavalCruiseCooldownAction extends Action {
   private long lastTime = System.currentTimeMillis();

   @Override
   protected Status perform(Blackboard blackboard) {
      long cooldown = (long)blackboard.computeIfAbsent(NavalAddresses.COOL_DOWN, () -> 20.0).intValue();
      long currentTime = System.currentTimeMillis();
      if (currentTime - this.lastTime < cooldown * 50L) {
         return Status.SUCCESS;
      } else {
         this.lastTime = currentTime;
         return Status.FAILURE;
      }
   }
}
