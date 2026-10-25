package com.verr1.taov.foundation.ai.air.conditions;

import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;

public class FlatChaseOrTossCondition extends Condition {
   private final IAirAwareness awareness;

   public FlatChaseOrTossCondition(IAirAwareness awareness) {
      this.awareness = awareness;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      boolean isSlow = this.awareness.targeter().isSlowTarget();
      boolean has_rocket = this.awareness.getWeapon(WeaponGroup.ROCKET, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_bomb = this.awareness.getWeapon(WeaponGroup.BOMB, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_torpedo = this.awareness.getWeapon(WeaponGroup.TORPEDO, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_bouncer = this.awareness.getWeapon(WeaponGroup.BOUNCER, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_dual_cannon = this.awareness.getWeapon(WeaponGroup.DUAL_CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN)
         != null;
      boolean has_cannon = this.awareness.getWeapon(WeaponGroup.CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_aa = this.awareness.getWeapon(WeaponGroup.AUTOCANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean no_other = !has_bomb && !has_torpedo && !has_bouncer;
      boolean can_chase = has_rocket || has_aa || has_cannon || has_dual_cannon;
      return (!isSlow || no_other) && can_chase;
   }
}
