package com.verr1.taov.experimental_naval.weapon;

import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallistics;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryAutonomySnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryMountSnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryReadinessSnapshot;
import org.jetbrains.annotations.NotNull;

public interface NavalBatteryView {
   @NotNull
   NavalBatteryId id();

   @NotNull
   String displayName();

   @NotNull
   NavalWeaponRole role();

   @NotNull
   NavalBatteryMountSnapshot mount();

   @NotNull
   NavalBatteryReadinessSnapshot readiness();

   @NotNull
   NavalWeaponBallistics ballistics();

   @NotNull
   NavalBatteryAutonomySnapshot autonomy();
}
