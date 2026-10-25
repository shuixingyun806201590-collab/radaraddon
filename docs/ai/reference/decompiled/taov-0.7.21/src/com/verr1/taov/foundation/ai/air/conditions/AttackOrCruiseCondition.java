package com.verr1.taov.foundation.ai.air.conditions;

import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import org.joml.Vector3dc;

public class AttackOrCruiseCondition extends Condition {
   private final IAirAwareness awareness;

   public AttackOrCruiseCondition(IAirAwareness awareness) {
      this.awareness = awareness;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      INonNullAITarget target = this.awareness.targeter().attackTarget();
      TargetStatus status = target.status();
      Vector3dc pt_wc = target.position();
      Vector3dc rel_wc = this.awareness.relativeTo(pt_wc);
      return rel_wc.length() < this.awareness.lostTargetDistance() && status != TargetStatus.FIXED_WAYPOINT;
   }
}
