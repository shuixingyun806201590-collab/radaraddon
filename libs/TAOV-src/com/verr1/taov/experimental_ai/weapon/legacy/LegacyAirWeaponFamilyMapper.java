package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import org.jetbrains.annotations.Nullable;

public final class LegacyAirWeaponFamilyMapper {
   private LegacyAirWeaponFamilyMapper() {
   }

   public static AirWeaponFamily map(@Nullable WeaponGroup group) {
      if (group == null) {
         return AirWeaponFamily.UNKNOWN;
      } else {
         return switch (group) {
            case BOMB -> AirWeaponFamily.RACKED_BOMB;
            case ROCKET -> AirWeaponFamily.RACKED_ROCKET;
            case TORPEDO -> AirWeaponFamily.RACKED_TORPEDO;
            case BOUNCER -> AirWeaponFamily.BOUNCING_BOMB;
            case AUTOCANNON -> AirWeaponFamily.AUTOCANNON;
            case CANNON -> AirWeaponFamily.BIG_CANNON;
            case DUAL_CANNON -> AirWeaponFamily.DUAL_CANNON;
         };
      }
   }
}
