package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountDefaults;
import com.verr1.taov.experimental_ai.weapon.projectile.AirProjectileRecipe;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

public final class LegacyAirWeaponDefinitionFactory {
   private LegacyAirWeaponDefinitionFactory() {
   }

   @NotNull
   public static AirWeaponDefinition from(@NotNull AIWeaponEnum legacyType) {
      String normalized = legacyType.name().toLowerCase(Locale.ROOT);
      AirWeaponFamily family = LegacyAirWeaponFamilyMapper.map(legacyType.group());
      AirProjectileRecipe recipe = new LegacyAirProjectileRecipe("legacy_recipe:" + normalized, legacyType.factory(), legacyType.group().processor());
      return new AirWeaponDefinition(
         "legacy:" + normalized,
         legacyType.asComponent().getString(),
         LegacyWeaponRoleMapper.map(legacyType.group()),
         family,
         recipe,
         defaultsFor(legacyType),
         AIWeaponEnum.class.getSimpleName(),
         legacyType.name()
      );
   }

   private static AirWeaponMountDefaults defaultsFor(AIWeaponEnum legacyType) {
      return AirWeaponMountDefaults.standard();
   }
}
