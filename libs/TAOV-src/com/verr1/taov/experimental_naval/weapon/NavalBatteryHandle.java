package com.verr1.taov.experimental_naval.weapon;

import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryFeedback;
import org.jetbrains.annotations.NotNull;

public interface NavalBatteryHandle {
   @NotNull
   NavalBatteryView view();

   @NotNull
   NavalBatteryController controller();

   @NotNull
   NavalBatteryFeedback feedback();

   @NotNull
   default NavalBatteryId id() {
      return this.view().id();
   }
}
