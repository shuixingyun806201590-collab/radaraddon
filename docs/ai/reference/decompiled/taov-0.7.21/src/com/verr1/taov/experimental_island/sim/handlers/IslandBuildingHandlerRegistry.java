package com.verr1.taov.experimental_island.sim.handlers;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class IslandBuildingHandlerRegistry {
   private final Map<String, IslandBuildingHandler> handlers = new LinkedHashMap<>();

   public IslandBuildingHandlerRegistry() {
      this.register(NoOpIslandBuildingHandler.INSTANCE);
   }

   public void register(IslandBuildingHandler handler) {
      this.handlers.put(Objects.requireNonNull(handler).id(), handler);
   }

   public IslandBuildingHandler get(String id) {
      return this.handlers.getOrDefault(id, NoOpIslandBuildingHandler.INSTANCE);
   }
}
