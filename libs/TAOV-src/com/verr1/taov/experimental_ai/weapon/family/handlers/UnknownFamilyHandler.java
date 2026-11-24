package com.verr1.taov.experimental_ai.weapon.family.handlers;

import com.verr1.taov.experimental_ai.weapon.AirUnknownWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilyHandler;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import org.jetbrains.annotations.NotNull;

public class UnknownFamilyHandler implements AirWeaponFamilyHandler {
   @NotNull
   @Override
   public AirWeaponFamily family() {
      return AirWeaponFamily.UNKNOWN;
   }

   @NotNull
   @Override
   public AirWeaponPhysics resolvePhysics(@NotNull AirWeaponMountContext context, @NotNull AirWeaponDefinition definition) {
      return new AirUnknownWeaponPhysics(
         context.config().launchEnvelope(), definition.sourceType(), "unknown_family:" + definition.family().name().toLowerCase()
      );
   }
}
