package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public interface AirWeaponView {
   @NotNull
   AirWeaponId id();

   @NotNull
   String displayName();

   @NotNull
   AirWeaponRole role();

   @NotNull
   AirWeaponMountSnapshot mount();

   @NotNull
   AirWeaponReadinessSnapshot readiness();

   @NotNull
   AirWeaponPhysics physics();
}
