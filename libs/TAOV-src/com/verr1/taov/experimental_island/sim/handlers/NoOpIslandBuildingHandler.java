package com.verr1.taov.experimental_island.sim.handlers;

public final class NoOpIslandBuildingHandler implements IslandBuildingHandler {
   public static final NoOpIslandBuildingHandler INSTANCE = new NoOpIslandBuildingHandler();

   private NoOpIslandBuildingHandler() {
   }

   @Override
   public String id() {
      return "noop";
   }
}
