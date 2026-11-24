package com.verr1.taov.experimental_naval.weapon.impl;

import com.verr1.taov.experimental_naval.weapon.NavalArsenal;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryHandle;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryId;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryView;
import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryFeedback;
import com.verr1.taov.experimental_naval.weapon.order.NavalBatteryOrder;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class DefaultNavalArsenal implements NavalArsenal {
   private final Supplier<? extends Collection<? extends NavalBatteryHandle>> handleSupplier;

   public DefaultNavalArsenal(@Nullable Supplier<? extends Collection<? extends NavalBatteryHandle>> handleSupplier) {
      this.handleSupplier = handleSupplier == null ? List::of : handleSupplier;
   }

   @NotNull
   protected List<NavalBatteryHandle> handles() {
      Collection<? extends NavalBatteryHandle> resolved = (Collection<? extends NavalBatteryHandle>)this.handleSupplier.get();
      return resolved != null && !resolved.isEmpty() ? List.copyOf(resolved) : List.of();
   }

   @NotNull
   @Override
   public List<NavalBatteryView> snapshot() {
      return this.handles().stream().map(NavalBatteryHandle::view).toList();
   }

   @NotNull
   @Override
   public List<NavalBatteryFeedback> feedbackSnapshot() {
      return this.handles().stream().map(NavalBatteryHandle::feedback).toList();
   }

   @Nullable
   @Override
   public NavalBatteryView find(@NotNull NavalBatteryId id) {
      for (NavalBatteryHandle handle : this.handles()) {
         if (handle.id().equals(id)) {
            return handle.view();
         }
      }

      return null;
   }

   @Nullable
   @Override
   public NavalBatteryFeedback feedback(@NotNull NavalBatteryId id) {
      for (NavalBatteryHandle handle : this.handles()) {
         if (handle.id().equals(id)) {
            return handle.feedback();
         }
      }

      return null;
   }

   @Override
   public boolean assign(@NotNull NavalBatteryId id, @NotNull NavalBatteryOrder order) {
      for (NavalBatteryHandle handle : this.handles()) {
         if (handle.id().equals(id)) {
            return handle.controller().acceptOrder(order);
         }
      }

      return false;
   }

   @Override
   public void clear(@NotNull NavalBatteryId id, @NotNull String reason) {
      for (NavalBatteryHandle handle : this.handles()) {
         if (handle.id().equals(id)) {
            handle.controller().clearOrder(reason);
            return;
         }
      }
   }
}
