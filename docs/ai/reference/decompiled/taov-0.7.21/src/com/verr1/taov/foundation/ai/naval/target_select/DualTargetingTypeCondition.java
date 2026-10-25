package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;

public class DualTargetingTypeCondition extends Condition {
   private final AITargetingTypes expected1;
   private final AITargetingTypes expected2;

   public DualTargetingTypeCondition(AITargetingTypes expected1, AITargetingTypes expected2) {
      this.expected1 = expected1;
      this.expected2 = expected2;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      AITargetingTypes current = blackboard.get(NavalAddresses.TARGETING);
      return current == this.expected1 || current == this.expected2;
   }
}
