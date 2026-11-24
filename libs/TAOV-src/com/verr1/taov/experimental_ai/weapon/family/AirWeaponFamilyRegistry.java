package com.verr1.taov.experimental_ai.weapon.family;

import java.util.EnumMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

public class AirWeaponFamilyRegistry {
   private final Map<AirWeaponFamily, AirWeaponFamilyHandler> handlers = new EnumMap<>(AirWeaponFamily.class);

   @NotNull
   public AirWeaponFamilyHandler register(@NotNull AirWeaponFamilyHandler handler) {
      this.handlers.put(handler.family(), handler);
      return handler;
   }

   public AirWeaponFamilyHandler get(AirWeaponFamily family) {
      return this.handlers.get(family);
   }

   @NotNull
   public AirWeaponFamilyHandler require(AirWeaponFamily family) {
      return this.get(family);
   }
}
