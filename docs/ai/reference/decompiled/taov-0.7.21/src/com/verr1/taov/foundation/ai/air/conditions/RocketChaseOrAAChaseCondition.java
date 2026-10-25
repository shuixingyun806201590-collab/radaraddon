package com.verr1.taov.foundation.ai.air.conditions;

import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;

public class RocketChaseOrAAChaseCondition extends Condition {
   private final IAirAwareness awareness;

   public RocketChaseOrAAChaseCondition(IAirAwareness awareness) {
      this.awareness = awareness;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      boolean isSlow = this.awareness.targeter().isSlowTarget();
      return this.awareness.getWeapon(WeaponGroup.ROCKET, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
   }
}
