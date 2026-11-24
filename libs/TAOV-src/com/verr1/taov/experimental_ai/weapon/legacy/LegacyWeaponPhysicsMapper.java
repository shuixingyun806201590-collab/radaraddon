package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysicsMapper;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountConfig;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class LegacyWeaponPhysicsMapper {
   private final AirWeaponPhysicsMapper mapper = new AirWeaponPhysicsMapper();

   @NotNull
   public AirWeaponPhysics resolve(@NotNull AIWeaponBlockEntity delegate) {
      return this.resolve(
         new AirWeaponMountConfig(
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
         ),
         delegate.currentWeapon().factory().property()
      );
   }

   @NotNull
   public AirWeaponPhysics resolve(@NotNull AirWeaponMountConfig config, @Nullable Object property) {
      return this.mapper.resolve(config, property);
   }
}
