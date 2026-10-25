package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;

public interface AirWeaponController {
   @NotNull
   AirWeaponId id();

   boolean tryFire();

   boolean tryFireAt(@NotNull Vector3dc var1);
}
