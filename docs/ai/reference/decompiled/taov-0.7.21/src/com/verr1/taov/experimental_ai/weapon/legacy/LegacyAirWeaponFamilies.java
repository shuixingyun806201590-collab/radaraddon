package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilyRegistry;
import com.verr1.taov.experimental_ai.weapon.family.handlers.PropertyDrivenFamilyHandler;
import com.verr1.taov.experimental_ai.weapon.family.handlers.UnknownFamilyHandler;
import org.jetbrains.annotations.NotNull;

public final class LegacyAirWeaponFamilies {
   private static final AirWeaponFamilyRegistry REGISTRY = createRegistry();

   private LegacyAirWeaponFamilies() {
   }

   @NotNull
   public static AirWeaponFamilyRegistry registry() {
      return REGISTRY;
   }

   private static AirWeaponFamilyRegistry createRegistry() {
      AirWeaponFamilyRegistry registry = new AirWeaponFamilyRegistry();
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.RACKED_BOMB));
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.RACKED_ROCKET));
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.RACKED_TORPEDO));
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.BOUNCING_BOMB));
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.AUTOCANNON));
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.BIG_CANNON));
      registry.register(new PropertyDrivenFamilyHandler(AirWeaponFamily.DUAL_CANNON));
      registry.register(new UnknownFamilyHandler());
      return registry;
   }
}
