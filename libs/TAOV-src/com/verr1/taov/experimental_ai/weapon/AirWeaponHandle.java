package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public interface AirWeaponHandle {
   @NotNull
   AirWeaponView view();

   @NotNull
   AirWeaponController controller();

   @NotNull
   default AirWeaponId id() {
      return this.view().id();
   }
}
