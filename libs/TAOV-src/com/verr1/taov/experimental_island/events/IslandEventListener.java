package com.verr1.taov.experimental_island.events;

import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public interface IslandEventListener<E extends IslandEvent> {
   Class<E> eventType();

   void onEvent(E var1, IslandSimulationFrame var2, IslandSimulationContext var3);
}
