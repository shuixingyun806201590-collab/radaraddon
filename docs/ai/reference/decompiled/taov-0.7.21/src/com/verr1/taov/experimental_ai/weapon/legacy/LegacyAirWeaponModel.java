package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinitionRegistry;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilyHandler;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilyRegistry;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import org.jetbrains.annotations.NotNull;

public final class LegacyAirWeaponModel {
   private LegacyAirWeaponModel() {
   }

   @NotNull
   public static AirWeaponDefinitionRegistry definitions() {
      return LegacyAirWeaponDefinitions.registry();
   }

   @NotNull
   public static AirWeaponFamilyRegistry families() {
      return LegacyAirWeaponFamilies.registry();
   }

   @NotNull
   public static AirWeaponDefinition definition(@NotNull AIWeaponEnum legacyType) {
      return LegacyAirWeaponDefinitions.require(legacyType);
   }

   @NotNull
   public static AirWeaponMountContext context(@NotNull AIWeaponBlockEntity delegate, @NotNull AIWeaponEnum legacyType) {
      return LegacyAirWeaponMountContexts.from(delegate, definition(legacyType));
   }

   @NotNull
   public static AirWeaponPhysics physics(@NotNull AIWeaponBlockEntity delegate, @NotNull AIWeaponEnum legacyType) {
      AirWeaponDefinition definition = definition(legacyType);
      AirWeaponMountContext context = LegacyAirWeaponMountContexts.from(delegate, definition);
      AirWeaponFamilyHandler handler = families().require(definition.family());
      return handler.resolvePhysics(context, definition);
   }
}
