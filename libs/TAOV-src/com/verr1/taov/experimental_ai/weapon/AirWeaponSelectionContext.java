package com.verr1.taov.experimental_ai.weapon;

import java.util.LinkedHashSet;
import java.util.Set;

public record AirWeaponSelectionContext(boolean requireReady, boolean preferLowerCooldown, boolean preferHigherRemain, Set<AirWeaponId> excludedIds) {
   public static final AirWeaponSelectionContext DEFAULT = new AirWeaponSelectionContext(true, true, true, Set.of());

   public AirWeaponSelectionContext(boolean requireReady, boolean preferLowerCooldown, boolean preferHigherRemain, Set<AirWeaponId> excludedIds) {
      excludedIds = excludedIds == null ? Set.of() : Set.copyOf(excludedIds);
      this.requireReady = requireReady;
      this.preferLowerCooldown = preferLowerCooldown;
      this.preferHigherRemain = preferHigherRemain;
      this.excludedIds = excludedIds;
   }

   public boolean allows(AirWeaponView weapon) {
      return weapon != null && !this.excludedIds.contains(weapon.id()) && (!this.requireReady || weapon.readiness().isReadyToFire());
   }

   public AirWeaponSelectionContext excluding(AirWeaponId weaponId) {
      if (weaponId == null) {
         return this;
      } else {
         Set<AirWeaponId> next = new LinkedHashSet<>(this.excludedIds);
         next.add(weaponId);
         return new AirWeaponSelectionContext(this.requireReady, this.preferLowerCooldown, this.preferHigherRemain, next);
      }
   }
}
