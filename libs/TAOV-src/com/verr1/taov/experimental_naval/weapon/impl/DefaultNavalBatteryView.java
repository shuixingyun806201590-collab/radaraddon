package com.verr1.taov.experimental_naval.weapon.impl;

import com.verr1.taov.experimental_naval.weapon.NavalBatteryId;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryView;
import com.verr1.taov.experimental_naval.weapon.NavalWeaponRole;
import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallistics;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryAutonomySnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryMountSnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryReadinessSnapshot;
import org.jetbrains.annotations.NotNull;

public record DefaultNavalBatteryView(
   NavalBatteryId id,
   @NotNull String displayName,
   NavalWeaponRole role,
   NavalBatteryMountSnapshot mount,
   NavalBatteryReadinessSnapshot readiness,
   NavalWeaponBallistics ballistics,
   NavalBatteryAutonomySnapshot autonomy
) implements NavalBatteryView {
   public DefaultNavalBatteryView(
      NavalBatteryId id,
      String displayName,
      NavalWeaponRole role,
      NavalBatteryMountSnapshot mount,
      NavalBatteryReadinessSnapshot readiness,
      NavalWeaponBallistics ballistics,
      NavalBatteryAutonomySnapshot autonomy
   ) {
      id = id == null ? NavalBatteryId.of(-1L, "unnamed_battery") : id;
      displayName = displayName != null && !displayName.isBlank() ? displayName : id.asKey();
      role = role == null ? NavalWeaponRole.UTILITY : role;
      if (mount == null) {
         throw new IllegalArgumentException("mount must not be null");
      } else if (readiness == null) {
         throw new IllegalArgumentException("readiness must not be null");
      } else if (ballistics == null) {
         throw new IllegalArgumentException("ballistics must not be null");
      } else if (autonomy == null) {
         throw new IllegalArgumentException("autonomy must not be null");
      } else {
         this.id = id;
         this.displayName = displayName;
         this.role = role;
         this.mount = mount;
         this.readiness = readiness;
         this.ballistics = ballistics;
         this.autonomy = autonomy;
      }
   }
}
