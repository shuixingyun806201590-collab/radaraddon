package com.verr1.taov.foundation.ai.air.conditions;

import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import org.jetbrains.annotations.NotNull;

public class AttackFlatOrAirCondition extends Condition {
   private final IAirAwareness awareness;

   public AttackFlatOrAirCondition(@NotNull IAirAwareness awareness) {
      this.awareness = awareness;
   }

   @Override
   protected boolean check(Blackboard blackboard) {
      INonNullAITarget aiTarget = this.awareness.targeter().attackTarget();
      boolean isGround = this.awareness.targeter().isGroundTarget();
      boolean isOnSea = this.awareness.targeter().isOnSea();
      boolean isSlow = this.awareness.targeter().isSlowTarget();
      boolean isBig = this.awareness.targeter().isBigTarget();
      boolean has_aa = this.awareness.getWeapon(WeaponGroup.AUTOCANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_ca = this.awareness.getWeapon(WeaponGroup.CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_da = this.awareness.getWeapon(WeaponGroup.DUAL_CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean can_not_attack_air = !has_aa && !has_ca && !has_da;
      boolean has_bmb = this.awareness.getWeapon(WeaponGroup.BOMB, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_rkt = this.awareness.getWeapon(WeaponGroup.ROCKET, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_tpd = this.awareness.getWeapon(WeaponGroup.TORPEDO, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      boolean has_bnc = this.awareness.getWeapon(WeaponGroup.BOUNCER, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null;
      if (!has_bmb && !has_rkt && !has_tpd && !has_bnc) {
         boolean var16 = true;
      } else {
         boolean var10000 = false;
      }

      return isSlow || isGround || can_not_attack_air;
   }
}
