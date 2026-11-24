package com.verr1.taov.experimental_island.events;

import com.verr1.taov.experimental_island.events.listeners.BuildingUpgradeAppearanceListener;
import com.verr1.taov.experimental_island.events.listeners.IslandNotificationListener;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;
import java.util.List;
import java.util.Objects;

public final class IslandEventDispatcher {
   private static final IslandEventDispatcher NO_OP = new IslandEventDispatcher(List.of());
   private final List<IslandEventListener<?>> listeners;

   public IslandEventDispatcher(List<IslandEventListener<?>> listeners) {
      this.listeners = List.copyOf(Objects.requireNonNull(listeners));
   }

   public static IslandEventDispatcher noOp() {
      return NO_OP;
   }

   public static IslandEventDispatcher standard() {
      return new IslandEventDispatcher(List.of(new BuildingUpgradeAppearanceListener(), new IslandNotificationListener()));
   }

   public void dispatchPending(IslandSimulationFrame frame, IslandSimulationContext context) {
      for (List<IslandEvent> pending = frame.drainEvents(); !pending.isEmpty(); pending = frame.drainEvents()) {
         for (IslandEvent event : pending) {
            this.dispatch(event, frame, context);
         }
      }
   }

   private void dispatch(IslandEvent event, IslandSimulationFrame frame, IslandSimulationContext context) {
      for (IslandEventListener<?> listener : this.listeners) {
         this.dispatchToListener(listener, event, frame, context);
      }
   }

   private void dispatchToListener(IslandEventListener listener, IslandEvent event, IslandSimulationFrame frame, IslandSimulationContext context) {
      if (listener.eventType().isInstance(event)) {
         listener.onEvent(event, frame, context);
      }
   }
}
