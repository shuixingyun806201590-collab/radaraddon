package com.verr1.taov.experimental_ai.weapon.family;

import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import org.jetbrains.annotations.NotNull;

public interface AirWeaponFamilyHandler {
   @NotNull
   AirWeaponFamily family();

   @NotNull
   AirWeaponPhysics resolvePhysics(@NotNull AirWeaponMountContext var1, @NotNull AirWeaponDefinition var2);
}
