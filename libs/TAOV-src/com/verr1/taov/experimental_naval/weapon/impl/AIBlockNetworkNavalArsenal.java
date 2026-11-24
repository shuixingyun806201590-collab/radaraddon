package com.verr1.taov.experimental_naval.weapon.impl;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryHandle;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

public class AIBlockNetworkNavalArsenal extends DefaultNavalArsenal {
   public AIBlockNetworkNavalArsenal(@Nullable Supplier<Optional<AIBlockNetwork>> networkSupplier) {
      super(() -> scanDirectHandles(networkSupplier == null ? Optional.empty() : networkSupplier.get()));
   }

   public static AIBlockNetworkNavalArsenal of(@Nullable TaovBlockEntityBase host) {
      return new AIBlockNetworkNavalArsenal(host == null ? Optional::empty : host::aiNetwork);
   }

   protected static List<NavalBatteryHandle> scanDirectHandles(@Nullable Optional<AIBlockNetwork> networkOptional) {
      if (networkOptional != null && !networkOptional.isEmpty()) {
         List<NavalBatteryHandle> handles = new ArrayList<>();
         networkOptional.get().forEachObject(NavalBatteryHandle.class, handles::add);
         return List.copyOf(handles);
      } else {
         return List.of();
      }
   }
}
