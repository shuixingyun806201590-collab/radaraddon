package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import org.jetbrains.annotations.Nullable;

public final class LegacyWeaponRoleMapper {
   private LegacyWeaponRoleMapper() {
   }

   public static AirWeaponRole map(@Nullable WeaponGroup group) {
      if (group == null) {
         return AirWeaponRole.UNKNOWN;
      } else {
         return switch (group) {
            case BOMB -> AirWeaponRole.BOMB;
            case ROCKET -> AirWeaponRole.ROCKET;
            case TORPEDO -> AirWeaponRole.TORPEDO;
            case BOUNCER -> AirWeaponRole.BOUNCER;
            case AUTOCANNON -> AirWeaponRole.AUTOCANNON;
            case CANNON -> AirWeaponRole.CANNON;
            case DUAL_CANNON -> AirWeaponRole.DUAL_CANNON;
         };
      }
   }
}
