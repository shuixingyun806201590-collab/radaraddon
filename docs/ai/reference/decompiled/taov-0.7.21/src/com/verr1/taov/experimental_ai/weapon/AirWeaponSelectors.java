package com.verr1.taov.experimental_ai.weapon;

import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

public final class AirWeaponSelectors {
   private AirWeaponSelectors() {
   }

   @Nullable
   public static AirWeaponView selectBest(Collection<? extends AirWeaponView> weapons, AirWeaponRole role, @Nullable AirWeaponSelectionContext context) {
      AirWeaponSelectionContext resolved = context == null ? AirWeaponSelectionContext.DEFAULT : context;
      return weapons != null && !weapons.isEmpty()
         ? weapons.stream().filter(Objects::nonNull).filter(weapon -> weapon.role() == role).filter(resolved::allows).min(comparator(resolved)).orElse(null)
         : null;
   }

   public static Comparator<AirWeaponView> comparator(@Nullable AirWeaponSelectionContext context) {
      AirWeaponSelectionContext resolved = context == null ? AirWeaponSelectionContext.DEFAULT : context;
      Comparator<AirWeaponView> comparator = Comparator.comparing(weapon -> !weapon.readiness().isReadyToFire());
      if (resolved.preferLowerCooldown()) {
         comparator = comparator.thenComparingInt(weapon -> Math.max(0, weapon.readiness().cooldownTicks()));
      }

      if (resolved.preferHigherRemain()) {
         comparator = comparator.thenComparingInt(weapon -> -Math.max(0, weapon.readiness().remain()));
      }

      return comparator.thenComparing(weapon -> weapon.id().value());
   }
}
