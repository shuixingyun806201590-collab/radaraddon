package com.verr1.taov.experimental_ai.weapon;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

public interface AirArsenal {
   @NotNull
   List<AirWeaponView> snapshot();

   @Nullable
   AirWeaponView find(AirWeaponId var1);

   @Nullable
   AirWeaponView select(AirWeaponRole var1, AirWeaponSelectionContext var2);

   boolean tryFire(AirWeaponId var1);

   boolean tryFireAt(AirWeaponId var1, @NotNull Vector3dc var2);

   default boolean tryFire(@NotNull AirWeaponFireRequest request) {
      return this.tryFireAt(request.weaponId(), request.directionInShip());
   }
}
