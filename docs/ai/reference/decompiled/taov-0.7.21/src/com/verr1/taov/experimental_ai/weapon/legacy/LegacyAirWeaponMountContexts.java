package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.experimental_ai.weapon.AirWeaponMountSnapshot;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountConfig;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountState;
import com.verr1.taov.experimental_ai.weapon.mount.SimpleAirWeaponMountContext;
import com.verr1.taov.experimental_ai.weapon.mount.StandardAirWeaponFirePolicy;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import org.jetbrains.annotations.NotNull;

public final class LegacyAirWeaponMountContexts {
   private static final StandardAirWeaponFirePolicy FIRE_POLICY = new StandardAirWeaponFirePolicy();

   private LegacyAirWeaponMountContexts() {
   }

   @NotNull
   public static AirWeaponMountContext from(@NotNull AIWeaponBlockEntity delegate, @NotNull AirWeaponDefinition definition) {
      return new SimpleAirWeaponMountContext(
         definition, configOf(delegate), stateOf(delegate), mountOf(delegate), delegate.level(), FIRE_POLICY, delegate, delegate.getShipOrGroundID()
      );
   }

   @NotNull
   public static AirWeaponMountConfig configOf(@NotNull AIWeaponBlockEntity delegate) {
      return new AirWeaponMountConfig(
         delegate.tossOffsetInShip(),
         delegate.muzzleVelocity(),
         delegate.addShipVelocity(),
         delegate.addShipAngularVelocity(),
         delegate.spread(),
         delegate.noGravity(),
         delegate.lifeTime(),
         delegate.maxRemains(),
         delegate.fireCooldown(),
         delegate.reloadCooldown(),
         delegate.getFuze(),
         delegate.getTracer()
      );
   }

   @NotNull
   public static AirWeaponMountState stateOf(@NotNull AIWeaponBlockEntity delegate) {
      IMultiTossableWeapon weapon = delegate.get(IMultiTossableWeapon.class);
      int remain = weapon == null ? 0 : weapon.remain();
      int cooldown = weapon == null ? Integer.MAX_VALUE : weapon.cooldown();
      return new AirWeaponMountState(remain, cooldown, false);
   }

   @NotNull
   public static AirWeaponMountSnapshot mountOf(@NotNull AIWeaponBlockEntity delegate) {
      return new AirWeaponMountSnapshot(
         delegate.positionInShip(),
         delegate.basePositionShip(),
         delegate.tossOffsetInShip(),
         delegate.headingInShip(),
         delegate.baseVelocity(),
         delegate.baseOmega(),
         delegate.s2wTransform()
      );
   }
}
