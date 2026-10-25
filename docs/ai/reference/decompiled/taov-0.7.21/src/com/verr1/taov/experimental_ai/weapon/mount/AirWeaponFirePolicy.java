package com.verr1.taov.experimental_ai.weapon.mount;

import com.verr1.taov.experimental_ai.weapon.AirWeaponReadinessSnapshot;
import org.jetbrains.annotations.NotNull;

public interface AirWeaponFirePolicy {
   @NotNull
   AirWeaponReadinessSnapshot snapshot(@NotNull AirWeaponMountConfig var1, @NotNull AirWeaponMountState var2);

   boolean canFire(@NotNull AirWeaponMountConfig var1, @NotNull AirWeaponMountState var2);

   @NotNull
   AirWeaponMountState onFire(@NotNull AirWeaponMountConfig var1, @NotNull AirWeaponMountState var2);

   @NotNull
   AirWeaponMountState tick(@NotNull AirWeaponMountConfig var1, @NotNull AirWeaponMountState var2);
}
