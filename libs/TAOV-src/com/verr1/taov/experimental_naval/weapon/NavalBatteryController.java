package com.verr1.taov.experimental_naval.weapon;

import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryFeedback;
import com.verr1.taov.experimental_naval.weapon.order.NavalBatteryOrder;
import org.jetbrains.annotations.NotNull;

public interface NavalBatteryController {
   @NotNull
   NavalBatteryId id();

   @NotNull
   NavalBatteryOrder currentOrder();

   @NotNull
   NavalBatteryFeedback feedback();

   boolean acceptOrder(@NotNull NavalBatteryOrder var1);

   void clearOrder(@NotNull String var1);
}
