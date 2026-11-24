package com.verr1.taov.experimental_ai.weapon;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

public class AIBlockNetworkAirArsenal extends DefaultAirArsenal {
   public AIBlockNetworkAirArsenal(@Nullable Supplier<Optional<AIBlockNetwork>> networkSupplier) {
      super(() -> scanDirectHandles(networkSupplier == null ? Optional.empty() : networkSupplier.get()));
   }

   public static AIBlockNetworkAirArsenal of(@Nullable TaovBlockEntityBase host) {
      return new AIBlockNetworkAirArsenal(host == null ? Optional::empty : host::aiNetwork);
   }

   protected static List<AirWeaponHandle> scanDirectHandles(@Nullable Optional<AIBlockNetwork> networkOptional) {
      if (networkOptional != null && !networkOptional.isEmpty()) {
         List<AirWeaponHandle> handles = new ArrayList<>();
         networkOptional.get().forEachObject(AirWeaponHandle.class, handles::add);
         return List.copyOf(handles);
      } else {
         return List.of();
      }
   }
}
