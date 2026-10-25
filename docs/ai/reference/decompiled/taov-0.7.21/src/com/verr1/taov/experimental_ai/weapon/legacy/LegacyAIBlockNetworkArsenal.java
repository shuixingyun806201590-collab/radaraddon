package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.experimental_ai.weapon.AirWeaponHandle;
import com.verr1.taov.experimental_ai.weapon.AirWeaponId;
import com.verr1.taov.experimental_ai.weapon.DefaultAirArsenal;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

public final class LegacyAIBlockNetworkArsenal extends DefaultAirArsenal {
   public LegacyAIBlockNetworkArsenal(@Nullable Supplier<Optional<AIBlockNetwork>> networkSupplier) {
      super(() -> scanAll(networkSupplier == null ? Optional.empty() : networkSupplier.get()));
   }

   public static LegacyAIBlockNetworkArsenal of(@Nullable TaovBlockEntityBase host) {
      return new LegacyAIBlockNetworkArsenal(host == null ? () -> Optional.empty() : host::aiNetwork);
   }

   private static List<AirWeaponHandle> scanAll(@Nullable Optional<AIBlockNetwork> networkOptional) {
      if (networkOptional != null && !networkOptional.isEmpty()) {
         AIBlockNetwork network = networkOptional.get();
         Map<AirWeaponId, AirWeaponHandle> handles = new LinkedHashMap<>();
         network.forEachObject(AirWeaponHandle.class, handle -> handles.put(handle.id(), handle));
         network.forEachObject(AIWeaponBlockEntity.class, block -> {
            AirWeaponId id = LegacyAIWeaponAdapter.idOf(block);
            handles.putIfAbsent(id, new LegacyAIWeaponAdapter(block));
         });
         return List.copyOf(handles.values());
      } else {
         return List.of();
      }
   }
}
