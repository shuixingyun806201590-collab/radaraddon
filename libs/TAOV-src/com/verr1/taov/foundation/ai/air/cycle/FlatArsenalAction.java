package com.verr1.taov.foundation.ai.air.cycle;

import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air.TaovAirTargeter;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirTargeter;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.LazyTimedRandom;
import java.util.Arrays;
import java.util.List;
import kotlin.Pair;
import org.jetbrains.annotations.Nullable;

public class FlatArsenalAction extends Action {
   public static final Address<WeaponGroup> CURRENT_SELECTED = new Address<>("FlatArsenalAction.currentSelected", WeaponGroup.class);
   private final LazyTimedRandom randomSel = new LazyTimedRandom(60000L);
   private final IAirAwareness awareness;

   public FlatArsenalAction(IAirAwareness awareness) {
      this.awareness = awareness;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      WeaponGroup currentGroup = blackboard.get(CURRENT_SELECTED);
      IAIWeapon currentWeapon = currentGroup == null ? null : this.getWeapon(currentGroup);
      boolean shouldChange = currentGroup == null || !capable(currentGroup, this.awareness.targeter());
      if (currentGroup == null || currentWeapon == null || this.randomSel.isDirty() || !currentWeapon.available() || shouldChange) {
         WeaponGroup reselected = this.reselect();
         TaovMod.LOGGER.debug("reselected weapon : {}", reselected);
         blackboard.set(CURRENT_SELECTED, reselected);
      }

      return Status.SUCCESS;
   }

   public static boolean capable(WeaponGroup type, IAirTargeter awareness) {
      boolean onSea = awareness.isOnSea();
      boolean slow = awareness.isSlowTarget();
      boolean big = awareness.isBigTarget();
      boolean ground = awareness.isGroundTarget();

      return switch (type) {
         case TORPEDO, BOUNCER -> onSea && ground && slow;
         case ROCKET, CANNON, DUAL_CANNON -> true;
         case AUTOCANNON -> !ground;
         case BOMB -> slow;
      };
   }

   public static boolean capable(WeaponGroup type, TaovAirTargeter.Evaluation evaluation) {
      boolean onSea = evaluation.isSea();
      boolean slow = evaluation.isSlow();
      boolean big = evaluation.isBig();
      boolean ground = evaluation.isGround();

      return switch (type) {
         case TORPEDO, BOUNCER -> onSea && ground && slow;
         case ROCKET, CANNON, DUAL_CANNON -> true;
         case AUTOCANNON -> !ground;
         case BOMB -> slow;
      };
   }

   @Nullable
   private WeaponGroup reselect() {
      double sel = this.randomSel.next();
      List<Pair<WeaponGroup, IMultiTossableWeapon>> weapons = Arrays.stream(WeaponGroup.values())
         .filter(v -> capable(v, this.awareness.targeter()))
         .map(v -> new Pair(v, this.getWeapon(v)))
         .filter(p -> p.getSecond() != null && ((IMultiTossableWeapon)p.getSecond()).available())
         .toList();
      List<Double> weights = weapons.stream().<IMultiTossableWeapon>map(Pair::getSecond).map(IAIWeapon::weight).toList();
      double totalWeight = weights.stream().mapToDouble(Double::doubleValue).sum();
      double accumWeight = 0.0;

      for (int i = 0; i < weapons.size(); i++) {
         accumWeight += weights.get(i) / totalWeight;
         if (sel <= accumWeight) {
            return (WeaponGroup)weapons.get(i).getFirst();
         }
      }

      return null;
   }

   @Nullable
   public IMultiTossableWeapon getWeapon(WeaponGroup group) {
      return this.awareness.getWeapon(group, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN);
   }
}
