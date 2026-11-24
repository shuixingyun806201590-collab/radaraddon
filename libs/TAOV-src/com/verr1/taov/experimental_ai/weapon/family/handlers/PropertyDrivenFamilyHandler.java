package com.verr1.taov.experimental_ai.weapon.family.handlers;

import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysicsMapper;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamilyHandler;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import org.jetbrains.annotations.NotNull;

public class PropertyDrivenFamilyHandler implements AirWeaponFamilyHandler {
   private final AirWeaponFamily family;
   private final AirWeaponPhysicsMapper mapper = new AirWeaponPhysicsMapper();

   public PropertyDrivenFamilyHandler(@NotNull AirWeaponFamily family) {
      this.family = family;
   }

   @NotNull
   @Override
   public AirWeaponFamily family() {
      return this.family;
   }

   @NotNull
   @Override
   public AirWeaponPhysics resolvePhysics(@NotNull AirWeaponMountContext context, @NotNull AirWeaponDefinition definition) {
      return this.mapper.resolve(context.config(), definition.recipe().property());
   }
}
