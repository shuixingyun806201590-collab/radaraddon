package com.verr1.taov.experimental_ai.weapon;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

public class DefaultAirArsenal implements AirArsenal {
   private final Supplier<? extends Collection<? extends AirWeaponHandle>> handleSupplier;

   public DefaultAirArsenal(@Nullable Supplier<? extends Collection<? extends AirWeaponHandle>> handleSupplier) {
      this.handleSupplier = handleSupplier == null ? List::of : handleSupplier;
   }

   @NotNull
   protected List<AirWeaponHandle> handles() {
      Collection<? extends AirWeaponHandle> resolved = (Collection<? extends AirWeaponHandle>)this.handleSupplier.get();
      return resolved != null && !resolved.isEmpty() ? List.copyOf(resolved) : List.of();
   }

   @NotNull
   @Override
   public List<AirWeaponView> snapshot() {
      return this.handles().stream().map(AirWeaponHandle::view).toList();
   }

   @Nullable
   @Override
   public AirWeaponView find(AirWeaponId id) {
      if (id == null) {
         return null;
      } else {
         for (AirWeaponHandle handle : this.handles()) {
            if (handle.id().equals(id)) {
               return handle.view();
            }
         }

         return null;
      }
   }

   @Nullable
   @Override
   public AirWeaponView select(AirWeaponRole role, AirWeaponSelectionContext context) {
      return AirWeaponSelectors.selectBest(this.snapshot(), role, context);
   }

   @Override
   public boolean tryFire(AirWeaponId id) {
      if (id == null) {
         return false;
      } else {
         for (AirWeaponHandle handle : this.handles()) {
            if (handle.id().equals(id)) {
               return handle.controller().tryFire();
            }
         }

         return false;
      }
   }

   @Override
   public boolean tryFireAt(AirWeaponId id, @NotNull Vector3dc directionInShip) {
      if (id == null) {
         return false;
      } else {
         for (AirWeaponHandle handle : this.handles()) {
            if (handle.id().equals(id)) {
               return handle.controller().tryFireAt(directionInShip);
            }
         }

         return false;
      }
   }
}
