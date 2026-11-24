package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;

public class TargetingTypeCondition extends Condition {
   private final AITargetingTypes expected;

   public TargetingTypeCondition(AITargetingTypes expected) {
      this.expected = expected;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      return blackboard.get(NavalAddresses.TARGETING) == this.expected;
   }
}
