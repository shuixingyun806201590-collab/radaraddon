package com.verr1.taov.experimental_naval.weapon;

import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryFeedback;
import com.verr1.taov.experimental_naval.weapon.order.NavalBatteryOrder;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface NavalArsenal {
   @NotNull
   List<NavalBatteryView> snapshot();

   @NotNull
   List<NavalBatteryFeedback> feedbackSnapshot();

   @Nullable
   NavalBatteryView find(@NotNull NavalBatteryId var1);

   @Nullable
   NavalBatteryFeedback feedback(@NotNull NavalBatteryId var1);

   boolean assign(@NotNull NavalBatteryId var1, @NotNull NavalBatteryOrder var2);

   void clear(@NotNull NavalBatteryId var1, @NotNull String var2);
}
