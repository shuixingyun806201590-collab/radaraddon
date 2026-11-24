package com.verr1.taov.experimental_ai.weapon.definition;

import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountConfig;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountDefaults;
import com.verr1.taov.experimental_ai.weapon.projectile.AirProjectileRecipe;
import org.jetbrains.annotations.NotNull;

public record AirWeaponDefinition(
   String id,
   String displayName,
   AirWeaponRole role,
   AirWeaponFamily family,
   AirProjectileRecipe recipe,
   AirWeaponMountDefaults defaults,
   String sourceType,
   String sourceId
) {
   public AirWeaponDefinition(
      String id,
      String displayName,
      AirWeaponRole role,
      AirWeaponFamily family,
      AirProjectileRecipe recipe,
      AirWeaponMountDefaults defaults,
      String sourceType,
      String sourceId
   ) {
      id = sanitize(id, "unknown");
      displayName = sanitize(displayName, id);
      role = role == null ? AirWeaponRole.UNKNOWN : role;
      family = family == null ? AirWeaponFamily.UNKNOWN : family;
      if (recipe == null) {
         throw new IllegalArgumentException("recipe cannot be null");
      } else {
         defaults = defaults == null ? AirWeaponMountDefaults.standard() : defaults;
         sourceType = sanitize(sourceType, "unknown");
         sourceId = sanitize(sourceId, id);
         this.id = id;
         this.displayName = displayName;
         this.role = role;
         this.family = family;
         this.recipe = recipe;
         this.defaults = defaults;
         this.sourceType = sourceType;
         this.sourceId = sourceId;
      }
   }

   @NotNull
   public AirWeaponMountConfig defaultMountConfig() {
      return AirWeaponMountConfig.fromDefaults(this.defaults);
   }

   @NotNull
   private static String sanitize(String value, String fallback) {
      if (value == null) {
         return fallback;
      } else {
         String normalized = value.trim();
         return normalized.isEmpty() ? fallback : normalized;
      }
   }
}
