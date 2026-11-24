package com.verr1.taov.experimental_island.sim;

public interface IslandProcessor {
   String id();

   void process(IslandSimulationFrame var1, IslandSimulationContext var2);
}
