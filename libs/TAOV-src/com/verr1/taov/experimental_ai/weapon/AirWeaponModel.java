package com.verr1.taov.experimental_ai.weapon;

import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinitionRegistry;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinitions;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilies;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilyRegistry;
import org.jetbrains.annotations.NotNull;

public final class AirWeaponModel {
   private AirWeaponModel() {
   }

   @NotNull
   public static AirWeaponDefinitionRegistry definitions() {
      return AirWeaponDefinitions.registry();
   }

   @NotNull
   public static AirWeaponFamilyRegistry families() {
      return AirWeaponFamilies.registry();
   }

   @NotNull
   public static AirWeaponDefinition defaultDefinition() {
      return AirWeaponDefinitions.defaultDefinition();
   }

   @NotNull
   public static AirWeaponDefinition definition(String id) {
      return AirWeaponDefinitions.require(id);
   }
}
